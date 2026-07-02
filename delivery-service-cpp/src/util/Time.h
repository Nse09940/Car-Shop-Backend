#pragma once

#include <chrono>
#include <string>

namespace delivery {

std::string utc_now();

std::string utc_at(std::chrono::system_clock::time_point time_point);

} // namespace delivery
