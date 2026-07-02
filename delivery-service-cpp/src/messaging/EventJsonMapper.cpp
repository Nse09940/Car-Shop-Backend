#include "messaging/EventJsonMapper.h"

#include <nlohmann/json.hpp>

namespace delivery {

using json = nlohmann::json;

std::optional<DeliveryCommand> parse_delivery_command(const std::string &payload) {
    auto root = json::parse(payload);
    if (root.value("eventType", "") != "DELIVERY_PLANNING_REQUESTED") {
        return std::nullopt;
    }

    DeliveryCommand command{
            root.at("eventId").get<std::string>(),
            root.at("traceId").get<std::string>(),
            root.at("orderId").get<std::string>(),
            root.at("orderType").get<std::string>(),
            std::nullopt,
            std::nullopt
    };

    if (root.contains("payload") && root["payload"].is_object()) {
        const auto &payload_node = root["payload"];
        if (payload_node.contains("carId") && !payload_node["carId"].is_null()) {
            command.car_id = payload_node["carId"].get<std::string>();
        }
        if (payload_node.contains("preferredStoreId") && !payload_node["preferredStoreId"].is_null()) {
            command.preferred_store_id = payload_node["preferredStoreId"].get<std::string>();
        }
    }
    return command;
}

} // namespace delivery
