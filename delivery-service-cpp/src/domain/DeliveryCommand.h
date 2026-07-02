#pragma once

#include <optional>
#include <string>

namespace delivery {

struct DeliveryCommand {
    std::string event_id;
    std::string trace_id;
    std::string order_id;
    std::string order_type;
    std::optional<std::string> car_id;
    std::optional<std::string> preferred_store_id;
};

} // namespace delivery
