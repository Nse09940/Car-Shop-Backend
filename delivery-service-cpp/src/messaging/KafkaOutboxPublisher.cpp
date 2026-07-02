#include "messaging/KafkaOutboxPublisher.h"

#include "coroutines/SleepAwaiter.h"
#include "util/Shutdown.h"

#include <chrono>
#include <iostream>
#include <pqxx/pqxx>
#include <stdexcept>
#include <thread>
#include <utility>
#include <vector>

namespace delivery {

KafkaOutboxPublisher::KafkaOutboxPublisher(AppConfig config, Database database)
        : config_(std::move(config)), database_(std::move(database)) {
    std::string err;
    std::unique_ptr<RdKafka::Conf> conf(RdKafka::Conf::create(RdKafka::Conf::CONF_GLOBAL));
    if (conf->set("bootstrap.servers", config_.kafka_bootstrap_servers, err) != RdKafka::Conf::CONF_OK) {
        throw std::runtime_error(err);
    }
    producer_.reset(RdKafka::Producer::create(conf.get(), err));
    if (!producer_) {
        throw std::runtime_error("Cannot create Kafka producer: " + err);
    }
}

void KafkaOutboxPublisher::run() const {
    while (is_running()) {
        publish_batch();
        std::this_thread::sleep_for(std::chrono::milliseconds(config_.outbox_interval_ms));
    }
    producer_->flush(5000);
}

Generator<KafkaOutboxPublisher::OutboxRow> KafkaOutboxPublisher::pending_events(int limit) const {
    auto rows = load_pending_rows(limit);
    for (auto &row : rows) {
        co_yield row;
    }
}

std::vector<KafkaOutboxPublisher::OutboxRow> KafkaOutboxPublisher::load_pending_rows(int limit) const {
    std::vector<OutboxRow> rows;
    auto connection = database_.connect();
    pqxx::work tx(connection);
    auto result = tx.exec_params(R"sql(
            select id, topic, aggregate_id, payload
            from outbox_events
            where published = false
            order by created_at
            limit $1
        )sql", limit);
    for (const auto &row : result) {
        rows.push_back({
                row["id"].c_str(),
                row["topic"].c_str(),
                row["aggregate_id"].c_str(),
                row["payload"].c_str()
        });
    }
    tx.commit();
    return rows;
}

void KafkaOutboxPublisher::publish_batch() const {
    publish_batch_async().get();
}

Task<void> KafkaOutboxPublisher::publish_batch_async() const {
    for (const auto &row : pending_events(20)) {
        bool published = co_await publish_with_retry(row);
        if (!published) {
            continue;
        }
        mark_published(row.id);
    }
    co_return;
}

Task<bool> KafkaOutboxPublisher::publish_with_retry(const OutboxRow &row) const {
    constexpr int max_attempts = 3;
    for (int attempt = 1; attempt <= max_attempts; ++attempt) {
        if (publish_once(row)) {
            co_return true;
        }
        if (attempt < max_attempts) {
            co_await sleep_for(backoff_delay(attempt));
        }
    }
    co_return false;
}

bool KafkaOutboxPublisher::publish_once(const OutboxRow &row) const {
    auto error = producer_->produce(
            row.topic,
            RdKafka::Topic::PARTITION_UA,
            RdKafka::Producer::RK_MSG_COPY,
            const_cast<char *>(row.payload.data()),
            row.payload.size(),
            row.key.data(),
            row.key.size(),
            0,
            nullptr);
    producer_->poll(0);
    if (error != RdKafka::ERR_NO_ERROR) {
        std::cerr << "Kafka publish failed for outbox " << row.id << ": "
                  << RdKafka::err2str(error) << std::endl;
        return false;
    }
    auto flush_error = producer_->flush(5000);
    if (flush_error != RdKafka::ERR_NO_ERROR) {
        std::cerr << "Kafka flush failed for outbox " << row.id << ": "
                  << RdKafka::err2str(flush_error) << std::endl;
        return false;
    }
    return true;
}

std::chrono::milliseconds KafkaOutboxPublisher::backoff_delay(int attempt) {
    return std::chrono::milliseconds(200 * attempt);
}

void KafkaOutboxPublisher::mark_published(const std::string &event_id) const {
    auto connection = database_.connect();
    pqxx::work tx(connection);
    tx.exec_params(R"sql(
        update outbox_events
        set published = true,
            published_at = now(),
            updated_at = now()
        where id = $1
    )sql", event_id);
    tx.commit();
}

} // namespace delivery
