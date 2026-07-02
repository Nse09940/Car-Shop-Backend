#include "util/Shutdown.h"

#include <atomic>
#include <csignal>

namespace delivery {
namespace {

std::atomic_bool running{true};

void signal_handler(int) {
    request_shutdown();
}

} // namespace

void install_signal_handlers() {
    std::signal(SIGINT, signal_handler);
    std::signal(SIGTERM, signal_handler);
}

bool is_running() {
    return running.load();
}

void request_shutdown() {
    running.store(false);
}

} // namespace delivery
