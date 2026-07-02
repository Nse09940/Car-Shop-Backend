#pragma once

#include "config/AppConfig.h"
#include "coroutines/Generator.h"
#include "coroutines/Task.h"
#include "persistence/Database.h"

#include <chrono>
#include <memory>
#include <librdkafka/rdkafkacpp.h>
#include <string>
#include <vector>

namespace delivery {

class KafkaOutboxPublisher {
public:
    KafkaOutboxPublisher(AppConfig config, Database database);

    void run() const;

private:
    struct OutboxRow {
        std::string id;
        std::string topic;
        std::string key;
        std::string payload;
    };

    [[nodiscard]] Generator<OutboxRow> pending_events(int limit) const;

    [[nodiscard]] std::vector<OutboxRow> load_pending_rows(int limit) const;

    void publish_batch() const;

    [[nodiscard]] Task<void> publish_batch_async() const;

    [[nodiscard]] Task<bool> publish_with_retry(const OutboxRow &row) const;

    [[nodiscard]] bool publish_once(const OutboxRow &row) const;

    [[nodiscard]] static std::chrono::milliseconds backoff_delay(int attempt);

    void mark_published(const std::string &event_id) const;

    AppConfig config_;
    Database database_;
    std::unique_ptr<RdKafka::Producer> producer_;
};

} // namespace delivery
