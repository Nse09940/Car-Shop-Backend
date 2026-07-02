#pragma once

#include "concurrency/BlockingQueue.h"
#include "domain/DeliveryCommand.h"
#include "service/DeliveryPlanner.h"

#include <thread>
#include <vector>

namespace delivery {

class WorkerPool {
public:
    WorkerPool(int worker_count, BlockingQueue<DeliveryCommand> &queue, DeliveryPlanner planner);

    void join();

private:
    void worker_loop(int worker_id) const;

    BlockingQueue<DeliveryCommand> &queue_;
    DeliveryPlanner planner_;
    std::vector<std::thread> workers_;
};

} // namespace delivery
