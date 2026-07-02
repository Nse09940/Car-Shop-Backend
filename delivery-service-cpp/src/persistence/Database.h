#pragma once

#include <pqxx/pqxx>

#include <string>

namespace delivery {

class Database {
public:
    explicit Database(std::string connection_string);

    [[nodiscard]] pqxx::connection connect() const;

    void migrate() const;

private:
    struct StoreSeed {
        const char *id;
        const char *code;
        const char *name;
        const char *address;
        int daily_capacity;
    };

    static void seed_stores(pqxx::work &tx);

    static void seed_slots(pqxx::work &tx);

    std::string connection_string_;
};

} // namespace delivery
