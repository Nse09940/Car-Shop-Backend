#include "util/Time.h"

#include <ctime>

namespace delivery {
namespace {

std::tm to_utc_tm(std::time_t time) {
    std::tm tm{};
#ifdef _WIN32
    gmtime_s(&tm, &time);
#else
    gmtime_r(&time, &tm);
#endif
    return tm;
}

std::string format_utc(std::time_t time) {
    std::tm tm = to_utc_tm(time);
    char buffer[32];
    std::strftime(buffer, sizeof(buffer), "%Y-%m-%dT%H:%M:%SZ", &tm);
    return buffer;
}

} // namespace

std::string utc_now() {
    auto now = std::chrono::system_clock::now();
    return format_utc(std::chrono::system_clock::to_time_t(now));
}

std::string utc_at(std::chrono::system_clock::time_point time_point) {
    return format_utc(std::chrono::system_clock::to_time_t(time_point));
}

} // namespace delivery
