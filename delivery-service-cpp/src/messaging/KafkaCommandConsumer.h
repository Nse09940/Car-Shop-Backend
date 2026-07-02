#pragma once

#include "concurrency/BlockingQueue.h"
#include "config/AppConfig.h"
#include "domain/DeliveryCommand.h"

#include <memory>
#include <librdkafka/rdkafkacpp.h>
#include <string>

namespace delivery {

class KafkaCommandConsumer {
public:
    KafkaCommandConsumer(const AppConfig &config, BlockingQueue<DeliveryCommand> &queue);

    ~KafkaCommandConsumer();

    void run();

private:
    static void set(RdKafka::Conf &conf, const std::string &name, const std::string &value);

    BlockingQueue<DeliveryCommand> &queue_;
    std::unique_ptr<RdKafka::KafkaConsumer> consumer_;
};

} // namespace delivery
