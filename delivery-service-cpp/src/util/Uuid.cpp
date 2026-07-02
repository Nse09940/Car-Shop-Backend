#include "util/Uuid.h"

#include <uuid/uuid.h>

namespace delivery {

std::string uuid_v4() {
    uuid_t id;
    uuid_generate(id);
    char buffer[37];
    uuid_unparse_lower(id, buffer);
    return buffer;
}

} // namespace delivery
