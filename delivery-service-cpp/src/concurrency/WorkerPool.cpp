#include "concurrency/WorkerPool.h"

#include "util/Shutdown.h"

#include <exception>
#include <iostream>
#include <utility>

namespace delivery {

WorkerPool::WorkerPool(int worker_count, BlockingQueue<DeliveryCommand> &queue, DeliveryPlanner planner)
        : queue_(queue), planner_(std::move(planner)) {
    for (int i = 0; i < worker_count; ++i) {
        workers_.emplace_back([this, i] { worker_loop(i); });
    }
}

void WorkerPool::join() {
    for (auto &worker : workers_) {
        if (worker.joinable()) {
            worker.join();
        }
    }
}

void WorkerPool::worker_loop(int worker_id) const {
    while (is_running()) {
        auto command = queue_.pop();
        if (!command.has_value()) {
            break;
        }
        try {
            planner_.process(*command);
        } catch (const std::exception &ex) {
            std::cerr << "Worker " << worker_id << " failed to process order "
                      << command->order_id << ": " << ex.what() << std::endl;
        }
    }
}

} // namespace delivery
