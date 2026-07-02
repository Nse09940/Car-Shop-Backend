#pragma once

#include <string>

namespace delivery {

struct SlotCandidate {
    std::string store_id;
    std::string store_code;
    std::string slot_id;
    std::string slot_start;
};

} // namespace delivery
