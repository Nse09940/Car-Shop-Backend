#include "coroutines/SleepAwaiter.h"

#include <thread>

namespace delivery {

SleepAwaiter::SleepAwaiter(std::chrono::milliseconds delay) : delay_(delay) {}

bool SleepAwaiter::await_ready() const noexcept {
    return delay_.count() <= 0;
}

void SleepAwaiter::await_suspend(std::coroutine_handle<> coroutine) const {
    std::thread([delay = delay_, coroutine] {
        std::this_thread::sleep_for(delay);
        coroutine.resume();
    }).detach();
}

void SleepAwaiter::await_resume() const noexcept {}

SleepAwaiter sleep_for(std::chrono::milliseconds delay) {
    return SleepAwaiter(delay);
}

} // namespace delivery
