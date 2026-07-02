#pragma once

#include <chrono>
#include <coroutine>

namespace delivery {

class SleepAwaiter {
public:
    explicit SleepAwaiter(std::chrono::milliseconds delay);

    [[nodiscard]] bool await_ready() const noexcept;

    void await_suspend(std::coroutine_handle<> coroutine) const;

    void await_resume() const noexcept;

private:
    std::chrono::milliseconds delay_;
};

SleepAwaiter sleep_for(std::chrono::milliseconds delay);

} // namespace delivery
