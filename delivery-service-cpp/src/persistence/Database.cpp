#include "persistence/Database.h"

#include "util/Time.h"
#include "util/Uuid.h"

#include <algorithm>
#include <chrono>
#include <utility>
#include <vector>

namespace delivery {

Database::Database(std::string connection_string) : connection_string_(std::move(connection_string)) {}

pqxx::connection Database::connect() const {
    return pqxx::connection(connection_string_);
}

void Database::migrate() const {
    auto connection = connect();
    pqxx::work tx(connection);

    tx.exec(R"sql(
        create table if not exists stores (
            id uuid primary key,
            code varchar(100) not null unique,
            name varchar(200) not null,
            address varchar(500) not null,
            active boolean not null default true,
            daily_capacity integer not null,
            created_at timestamptz not null default now(),
            updated_at timestamptz not null default now()
        )
    )sql");

    tx.exec(R"sql(
        create table if not exists store_capacity_slots (
            id uuid primary key,
            store_id uuid not null references stores(id),
            slot_start timestamptz not null,
            slot_end timestamptz not null,
            capacity integer not null,
            reserved integer not null default 0,
            created_at timestamptz not null default now(),
            updated_at timestamptz not null default now()
        )
    )sql");

    tx.exec(R"sql(
        create unique index if not exists uq_store_capacity_slots_store_start
        on store_capacity_slots(store_id, slot_start)
    )sql");

    tx.exec(R"sql(
        create table if not exists delivery_tasks (
            id uuid primary key,
            order_id uuid not null unique,
            order_type varchar(50) not null,
            car_id uuid,
            store_id uuid references stores(id),
            status varchar(50) not null,
            planned_handover_at timestamptz,
            failure_reason varchar(500),
            source_event_id uuid not null,
            result_event_id uuid,
            created_at timestamptz not null default now(),
            updated_at timestamptz not null default now()
        )
    )sql");

    tx.exec(R"sql(
        create table if not exists processed_events (
            id uuid primary key,
            event_type varchar(100) not null,
            trace_id varchar(100) not null,
            order_id uuid not null,
            processed_at timestamptz not null
        )
    )sql");

    tx.exec(R"sql(
        create table if not exists outbox_events (
            id uuid primary key,
            event_type varchar(100) not null,
            topic varchar(200) not null,
            aggregate_id uuid not null,
            trace_id varchar(100) not null,
            payload text not null,
            published boolean not null default false,
            published_at timestamptz,
            created_at timestamptz not null default now(),
            updated_at timestamptz not null default now()
        )
    )sql");

    tx.exec(R"sql(
        create index if not exists idx_outbox_events_pending
        on outbox_events(published, created_at)
    )sql");

    seed_stores(tx);
    seed_slots(tx);
    tx.commit();
}

void Database::seed_stores(pqxx::work &tx) {
    const std::vector<StoreSeed> stores = {
            {"10000000-0000-0000-0000-000000000101", "MAIN_SHOWROOM", "Main Showroom", "Central avenue, 1", 12},
            {"10000000-0000-0000-0000-000000000102", "NORTH_STORE", "North Store", "North street, 10", 8},
            {"10000000-0000-0000-0000-000000000103", "SOUTH_STORE", "South Store", "South street, 22", 8},
            {"10000000-0000-0000-0000-000000000104", "AIRPORT_BRANCH", "Airport Branch", "Airport road, 5", 6}
    };

    for (const auto &store : stores) {
        tx.exec_params(R"sql(
            insert into stores (id, code, name, address, active, daily_capacity, created_at, updated_at)
            values ($1, $2, $3, $4, true, $5, now(), now())
            on conflict (id) do update set
                code = excluded.code,
                name = excluded.name,
                address = excluded.address,
                active = excluded.active,
                daily_capacity = excluded.daily_capacity,
                updated_at = now()
        )sql", store.id, store.code, store.name, store.address, store.daily_capacity);
    }
}

void Database::seed_slots(pqxx::work &tx) {
    const pqxx::result stores = tx.exec("select id, daily_capacity from stores where active = true");
    const auto now = std::chrono::system_clock::now();
    const std::vector<int> business_hours = {10, 12, 14, 16};

    for (const auto &store : stores) {
        const std::string store_id = store["id"].c_str();
        const int daily_capacity = store["daily_capacity"].as<int>();
        const int slot_capacity = std::max(1, daily_capacity / static_cast<int>(business_hours.size()));
        for (int day = 1; day <= 7; ++day) {
            for (int hour : business_hours) {
                auto slot_start = now + std::chrono::hours(24 * day + hour);
                auto slot_end = slot_start + std::chrono::hours(1);
                tx.exec_params(R"sql(
                    insert into store_capacity_slots
                        (id, store_id, slot_start, slot_end, capacity, reserved, created_at, updated_at)
                    values ($1, $2, $3::timestamptz, $4::timestamptz, $5, 0, now(), now())
                    on conflict (store_id, slot_start) do nothing
                )sql", uuid_v4(), store_id, utc_at(slot_start), utc_at(slot_end), slot_capacity);
            }
        }
    }
}

} // namespace delivery
