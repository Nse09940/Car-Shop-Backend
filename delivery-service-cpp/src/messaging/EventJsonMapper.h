#pragma once

#include "domain/DeliveryCommand.h"

#include <optional>
#include <string>

namespace delivery {

std::optional<DeliveryCommand> parse_delivery_command(const std::string &payload);

} // namespace delivery
