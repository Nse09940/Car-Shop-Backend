#pragma once

#include <coroutine>
#include <exception>
#include <iterator>
#include <optional>
#include <utility>

namespace delivery {

template <typename T>
class Generator {
public:
    struct promise_type {
        std::optional<T> current_value;
        std::exception_ptr exception;

        Generator get_return_object() {
            return Generator(std::coroutine_handle<promise_type>::from_promise(*this));
        }

        std::suspend_always initial_suspend() noexcept {
            return {};
        }

        std::suspend_always final_suspend() noexcept {
            return {};
        }

        std::suspend_always yield_value(T value) noexcept {
            current_value = std::move(value);
            return {};
        }

        void return_void() noexcept {}

        void unhandled_exception() {
            exception = std::current_exception();
        }
    };

    class iterator {
    public:
        using handle_type = std::coroutine_handle<promise_type>;

        iterator() = default;

        explicit iterator(handle_type coroutine) : coroutine_(coroutine) {
            advance();
        }

        iterator &operator++() {
            advance();
            return *this;
        }

        const T &operator*() const {
            return *coroutine_.promise().current_value;
        }

        const T *operator->() const {
            return &*coroutine_.promise().current_value;
        }

        bool operator==(std::default_sentinel_t) const {
            return !coroutine_ || coroutine_.done();
        }

    private:
        void advance() {
            coroutine_.resume();
            if (coroutine_.done() && coroutine_.promise().exception) {
                std::rethrow_exception(coroutine_.promise().exception);
            }
        }

        handle_type coroutine_;
    };

    Generator(const Generator &) = delete;

    Generator &operator=(const Generator &) = delete;

    Generator(Generator &&other) noexcept : coroutine_(std::exchange(other.coroutine_, {})) {}

    Generator &operator=(Generator &&other) noexcept {
        if (this != &other) {
            if (coroutine_) {
                coroutine_.destroy();
            }
            coroutine_ = std::exchange(other.coroutine_, {});
        }
        return *this;
    }

    ~Generator() {
        if (coroutine_) {
            coroutine_.destroy();
        }
    }

    iterator begin() {
        return iterator(coroutine_);
    }

    std::default_sentinel_t end() const noexcept {
        return {};
    }

private:
    using handle_type = std::coroutine_handle<promise_type>;

    explicit Generator(handle_type coroutine) : coroutine_(coroutine) {}

    handle_type coroutine_;
};

} // namespace delivery
