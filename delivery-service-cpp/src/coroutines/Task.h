#pragma once

#include <condition_variable>
#include <coroutine>
#include <exception>
#include <mutex>
#include <optional>
#include <utility>

namespace delivery {

template <typename T>
class Task {
public:
    struct promise_type {
        std::mutex mutex;
        std::condition_variable completed_cv;
        std::optional<T> value;
        std::exception_ptr exception;
        std::coroutine_handle<> continuation;
        bool completed = false;

        Task get_return_object() {
            return Task(std::coroutine_handle<promise_type>::from_promise(*this));
        }

        std::suspend_never initial_suspend() noexcept {
            return {};
        }

        auto final_suspend() noexcept {
            struct FinalAwaiter {
                bool await_ready() noexcept {
                    return false;
                }

                void await_suspend(std::coroutine_handle<promise_type> coroutine) noexcept {
                    auto &promise = coroutine.promise();
                    std::coroutine_handle<> continuation;
                    {
                        std::lock_guard lock(promise.mutex);
                        promise.completed = true;
                        continuation = promise.continuation;
                    }
                    promise.completed_cv.notify_all();
                    if (continuation) {
                        continuation.resume();
                    }
                }

                void await_resume() noexcept {}
            };
            return FinalAwaiter{};
        }

        void return_value(T result) {
            value = std::move(result);
        }

        void unhandled_exception() {
            exception = std::current_exception();
        }
    };

    Task(const Task &) = delete;

    Task &operator=(const Task &) = delete;

    Task(Task &&other) noexcept : coroutine_(std::exchange(other.coroutine_, {})) {}

    Task &operator=(Task &&other) noexcept {
        if (this != &other) {
            if (coroutine_) {
                coroutine_.destroy();
            }
            coroutine_ = std::exchange(other.coroutine_, {});
        }
        return *this;
    }

    ~Task() {
        if (coroutine_) {
            coroutine_.destroy();
        }
    }

    T get() {
        auto &promise = coroutine_.promise();
        std::unique_lock lock(promise.mutex);
        promise.completed_cv.wait(lock, [&] { return promise.completed; });
        if (promise.exception) {
            std::rethrow_exception(promise.exception);
        }
        return std::move(*promise.value);
    }

    bool await_ready() const {
        std::lock_guard lock(coroutine_.promise().mutex);
        return coroutine_.promise().completed;
    }

    bool await_suspend(std::coroutine_handle<> continuation) {
        auto &promise = coroutine_.promise();
        std::lock_guard lock(promise.mutex);
        if (promise.completed) {
            return false;
        }
        promise.continuation = continuation;
        return true;
    }

    T await_resume() {
        auto &promise = coroutine_.promise();
        if (promise.exception) {
            std::rethrow_exception(promise.exception);
        }
        return std::move(*promise.value);
    }

private:
    using handle_type = std::coroutine_handle<promise_type>;

    explicit Task(handle_type coroutine) : coroutine_(coroutine) {}

    handle_type coroutine_;
};

template <>
class Task<void> {
public:
    struct promise_type {
        std::mutex mutex;
        std::condition_variable completed_cv;
        std::exception_ptr exception;
        std::coroutine_handle<> continuation;
        bool completed = false;

        Task get_return_object() {
            return Task(std::coroutine_handle<promise_type>::from_promise(*this));
        }

        std::suspend_never initial_suspend() noexcept {
            return {};
        }

        auto final_suspend() noexcept {
            struct FinalAwaiter {
                bool await_ready() noexcept {
                    return false;
                }

                void await_suspend(std::coroutine_handle<promise_type> coroutine) noexcept {
                    auto &promise = coroutine.promise();
                    std::coroutine_handle<> continuation;
                    {
                        std::lock_guard lock(promise.mutex);
                        promise.completed = true;
                        continuation = promise.continuation;
                    }
                    promise.completed_cv.notify_all();
                    if (continuation) {
                        continuation.resume();
                    }
                }

                void await_resume() noexcept {}
            };
            return FinalAwaiter{};
        }

        void return_void() noexcept {}

        void unhandled_exception() {
            exception = std::current_exception();
        }
    };

    Task(const Task &) = delete;

    Task &operator=(const Task &) = delete;

    Task(Task &&other) noexcept : coroutine_(std::exchange(other.coroutine_, {})) {}

    Task &operator=(Task &&other) noexcept {
        if (this != &other) {
            if (coroutine_) {
                coroutine_.destroy();
            }
            coroutine_ = std::exchange(other.coroutine_, {});
        }
        return *this;
    }

    ~Task() {
        if (coroutine_) {
            coroutine_.destroy();
        }
    }

    void get() {
        auto &promise = coroutine_.promise();
        std::unique_lock lock(promise.mutex);
        promise.completed_cv.wait(lock, [&] { return promise.completed; });
        if (promise.exception) {
            std::rethrow_exception(promise.exception);
        }
    }

    bool await_ready() const {
        std::lock_guard lock(coroutine_.promise().mutex);
        return coroutine_.promise().completed;
    }

    bool await_suspend(std::coroutine_handle<> continuation) {
        auto &promise = coroutine_.promise();
        std::lock_guard lock(promise.mutex);
        if (promise.completed) {
            return false;
        }
        promise.continuation = continuation;
        return true;
    }

    void await_resume() {
        auto &promise = coroutine_.promise();
        if (promise.exception) {
            std::rethrow_exception(promise.exception);
        }
    }

private:
    using handle_type = std::coroutine_handle<promise_type>;

    explicit Task(handle_type coroutine) : coroutine_(coroutine) {}

    handle_type coroutine_;
};

} // namespace delivery
