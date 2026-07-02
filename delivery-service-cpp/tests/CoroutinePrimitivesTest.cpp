#include "coroutines/Generator.h"
#include "coroutines/SleepAwaiter.h"
#include "coroutines/Task.h"

#include <gtest/gtest.h>

#include <chrono>
#include <vector>

namespace delivery {
namespace {

Generator<int> numbers() {
    co_yield 1;
    co_yield 2;
    co_yield 3;
}

Task<int> returns_value() {
    co_return 42;
}

Task<int> waits_then_returns_value() {
    co_await sleep_for(std::chrono::milliseconds(5));
    co_return 7;
}

Task<void> awaits_nested_task(std::vector<int> &values) {
    for (int value : numbers()) {
        values.push_back(value);
    }
    values.push_back(co_await returns_value());
    co_return;
}

} // namespace

TEST(CoroutinePrimitivesTest, GeneratorYieldsValuesInOrder) {
    std::vector<int> values;

    for (int value : numbers()) {
        values.push_back(value);
    }

    EXPECT_EQ((std::vector<int>{1, 2, 3}), values);
}

TEST(CoroutinePrimitivesTest, TaskReturnsValue) {
    EXPECT_EQ(42, returns_value().get());
}

TEST(CoroutinePrimitivesTest, TaskCanAwaitSleep) {
    auto start = std::chrono::steady_clock::now();

    int value = waits_then_returns_value().get();

    auto elapsed = std::chrono::steady_clock::now() - start;
    EXPECT_EQ(7, value);
    EXPECT_GE(elapsed, std::chrono::milliseconds(1));
}

TEST(CoroutinePrimitivesTest, TaskCanAwaitNestedTask) {
    std::vector<int> values;

    awaits_nested_task(values).get();

    EXPECT_EQ((std::vector<int>{1, 2, 3, 42}), values);
}

} // namespace delivery
