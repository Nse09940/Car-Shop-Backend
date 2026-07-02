#include "config/AppConfig.h"

#include <cstdlib>
#include <string_view>

namespace delivery {
namespace {

std::string env_or(std::string_view name, std::string fallback) {
    const char *value = std::getenv(std::string(name).c_str());
    if (value == nullptr || std::string(value).empty()) {
        return fallback;
    }
    return value;
}

int env_int_or(std::string_view name, int fallback) {
    const char *value = std::getenv(std::string(name).c_str());
    if (value == nullptr || std::string(value).empty()) {
        return fallback;
    }
    return std::stoi(value);
}

} // namespace

AppConfig AppConfig::from_env() {
    return AppConfig{
            env_or("APP_DB_HOST", "localhost"),
            env_or("APP_DB_PORT", "5435"),
            env_or("APP_DB_NAME", "delivery_db"),
            env_or("APP_DB_USER", "postgres"),
            env_or("APP_DB_PASSWORD", "postgres"),
            env_or("APP_KAFKA_BOOTSTRAP_SERVERS", "localhost:9092"),
            env_or("APP_CONSUMER_GROUP", "delivery-service-cpp"),
            env_int_or("APP_WORKER_THREADS", 4),
            env_int_or("APP_QUEUE_CAPACITY", 256),
            env_int_or("APP_OUTBOX_INTERVAL_MS", 1000)
    };
}

std::string AppConfig::connection_string() const {
    return "host=" + db_host
            + " port=" + db_port
            + " dbname=" + db_name
            + " user=" + db_user
            + " password=" + db_password;
}

} // namespace delivery
