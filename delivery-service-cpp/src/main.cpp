#include "concurrency/BlockingQueue.h"
#include "concurrency/WorkerPool.h"
#include "config/AppConfig.h"
#include "domain/DeliveryCommand.h"
#include "messaging/KafkaCommandConsumer.h"
#include "messaging/KafkaOutboxPublisher.h"
#include "persistence/Database.h"
#include "service/DeliveryPlanner.h"
#include "util/Shutdown.h"

#include <chrono>
#include <exception>
#include <iostream>
#include <thread>

int main() {
    using namespace delivery;

    install_signal_handlers();

    try {
        AppConfig config = AppConfig::from_env();
        Database database(config.connection_string());
        database.migrate();

        BlockingQueue<DeliveryCommand> queue(static_cast<std::size_t>(config.queue_capacity));
        DeliveryPlanner planner(database);
        WorkerPool worker_pool(config.worker_threads, queue, planner);
        KafkaOutboxPublisher outbox_publisher(config, database);
        KafkaCommandConsumer consumer(config, queue);

        std::thread outbox_thread([&] { outbox_publisher.run(); });
        std::thread consumer_thread([&] { consumer.run(); });

        std::cout << "delivery-service-cpp started with " << config.worker_threads
                  << " worker threads" << std::endl;

        while (is_running()) {
            std::this_thread::sleep_for(std::chrono::seconds(1));
        }

        queue.close();
        if (consumer_thread.joinable()) {
            consumer_thread.join();
        }
        worker_pool.join();
        if (outbox_thread.joinable()) {
            outbox_thread.join();
        }

        std::cout << "delivery-service-cpp stopped" << std::endl;
        return 0;
    } catch (const std::exception &ex) {
        std::cerr << "Fatal error: " << ex.what() << std::endl;
        return 1;
    }
}
