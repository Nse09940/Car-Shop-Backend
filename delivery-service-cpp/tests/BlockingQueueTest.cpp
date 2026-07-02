#include "concurrency/BlockingQueue.h"

#include <gtest/gtest.h>

#include <chrono>
#include <optional>
#include <thread>
#include <vector>

namespace delivery {

TEST(BlockingQueueTest, PushAndPopSingleValue) {
    BlockingQueue<int> queue(2);

    ASSERT_TRUE(queue.push(10));
    auto value = queue.pop();

    ASSERT_TRUE(value.has_value());
    EXPECT_EQ(10, value.value());
}

TEST(BlockingQueueTest, CloseMakesPopReturnEmpty) {
    BlockingQueue<int> queue(2);

    queue.close();
    auto value = queue.pop();

    EXPECT_FALSE(value.has_value());
}

TEST(BlockingQueueTest, CloseMakesPushFail) {
    BlockingQueue<int> queue(2);

    queue.close();

    EXPECT_FALSE(queue.push(1));
}

TEST(BlockingQueueTest, SupportsProducerConsumerThreads) {
    BlockingQueue<int> queue(4);
    std::vector<int> consumed;

    std::thread producer([&] {
        for (int value = 1; value <= 3; ++value) {
            queue.push(value);
        }
        queue.close();
    });

    std::thread consumer([&] {
        while (true) {
            std::optional<int> value = queue.pop();
            if (!value.has_value()) {
                break;
            }
            consumed.push_back(value.value());
        }
    });

    producer.join();
    consumer.join();

    EXPECT_EQ((std::vector<int>{1, 2, 3}), consumed);
}

} // namespace delivery
