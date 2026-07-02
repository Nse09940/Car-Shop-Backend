#pragma once

#include <string>

namespace delivery {

struct AppConfig {
    std::string db_host;
    std::string db_port;
    std::string db_name;
    std::string db_user;
    std::string db_password;
    std::string kafka_bootstrap_servers;
    std::string consumer_group;
    int worker_threads;
    int queue_capacity;
    int outbox_interval_ms;

    static AppConfig from_env();

    [[nodiscard]] std::string connection_string() const;
};

} // namespace delivery
