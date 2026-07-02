#include "messaging/KafkaCommandConsumer.h"

#include "messaging/EventJsonMapper.h"
#include "util/Shutdown.h"

#include <exception>
#include <iostream>
#include <stdexcept>
#include <utility>

namespace delivery {

KafkaCommandConsumer::KafkaCommandConsumer(const AppConfig &config, BlockingQueue<DeliveryCommand> &queue)
        : queue_(queue) {
    std::string err;
    std::unique_ptr<RdKafka::Conf> conf(RdKafka::Conf::create(RdKafka::Conf::CONF_GLOBAL));
    set(*conf, "bootstrap.servers", config.kafka_bootstrap_servers);
    set(*conf, "group.id", config.consumer_group);
    set(*conf, "enable.auto.commit", "false");
    set(*conf, "auto.offset.reset", "earliest");

    consumer_.reset(RdKafka::KafkaConsumer::create(conf.get(), err));
    if (!consumer_) {
        throw std::runtime_error("Cannot create Kafka consumer: " + err);
    }
    const auto error = consumer_->subscribe({"delivery.commands"});
    if (error != RdKafka::ERR_NO_ERROR) {
        throw std::runtime_error("Cannot subscribe to delivery.commands: " + RdKafka::err2str(error));
    }
}

KafkaCommandConsumer::~KafkaCommandConsumer() {
    if (consumer_) {
        consumer_->close();
    }
    RdKafka::wait_destroyed(5000);
}

void KafkaCommandConsumer::run() {
    while (is_running()) {
        std::unique_ptr<RdKafka::Message> message(consumer_->consume(1000));
        if (message->err() == RdKafka::ERR__TIMED_OUT) {
            continue;
        }
        if (message->err() != RdKafka::ERR_NO_ERROR) {
            std::cerr << "Kafka consume error: " << message->errstr() << std::endl;
            continue;
        }

        std::string payload(static_cast<const char *>(message->payload()), message->len());
        try {
            auto command = parse_delivery_command(payload);
            if (command.has_value()) {
                queue_.push(std::move(*command));
            }
        } catch (const std::exception &ex) {
            std::cerr << "Cannot parse delivery command: " << ex.what() << std::endl;
        }
    }
}

void KafkaCommandConsumer::set(RdKafka::Conf &conf, const std::string &name, const std::string &value) {
    std::string err;
    if (conf.set(name, value, err) != RdKafka::Conf::CONF_OK) {
        throw std::runtime_error("Kafka config error for " + name + ": " + err);
    }
}

} // namespace delivery
