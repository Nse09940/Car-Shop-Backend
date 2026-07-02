#include "service/DeliveryPlanner.h"

#include "util/Time.h"
#include "util/Uuid.h"

#include <nlohmann/json.hpp>

#include <iostream>
#include <utility>

namespace delivery {

using json = nlohmann::json;

DeliveryPlanner::DeliveryPlanner(Database database) : database_(std::move(database)) {}

void DeliveryPlanner::process(const DeliveryCommand &command) const {
    auto connection = database_.connect();
    pqxx::work tx(connection);

    if (is_processed(tx, command.event_id)) {
        tx.commit();
        return;
    }

    const std::string task_id = find_or_create_task(tx, command);
    const pqxx::row task = tx.exec_params1(
            "select status, result_event_id from delivery_tasks where id = $1",
            task_id);

    const std::string status = task["status"].c_str();
    if (status == "READY_FOR_HANDOVER" && !task["result_event_id"].is_null()) {
        mark_processed(tx, command);
        tx.commit();
        return;
    }

    const auto slot = reserve_slot(tx, command.preferred_store_id);
    if (!slot.has_value()) {
        fail_task(tx, task_id, command, "No available handover slot");
        mark_processed(tx, command);
        tx.commit();
        return;
    }

    const std::string result_event_id = uuid_v4();
    tx.exec_params(R"sql(
        update delivery_tasks
        set store_id = $1,
            status = 'READY_FOR_HANDOVER',
            planned_handover_at = $2::timestamptz,
            failure_reason = null,
            result_event_id = $3,
            updated_at = now()
        where id = $4
    )sql", slot->store_id, slot->slot_start, result_event_id, task_id);

    enqueue_ready_event(tx, command, task_id, *slot, result_event_id);
    mark_processed(tx, command);
    tx.commit();

    std::cout << "Planned delivery task " << task_id
              << " for order " << command.order_id
              << " at " << slot->store_code
              << " / " << slot->slot_start << std::endl;
}

bool DeliveryPlanner::is_processed(pqxx::work &tx, const std::string &event_id) {
    return !tx.exec_params("select 1 from processed_events where id = $1", event_id).empty();
}

void DeliveryPlanner::mark_processed(pqxx::work &tx, const DeliveryCommand &command) {
    tx.exec_params(R"sql(
        insert into processed_events (id, event_type, trace_id, order_id, processed_at)
        values ($1, 'DELIVERY_PLANNING_REQUESTED', $2, $3, now())
        on conflict (id) do nothing
    )sql", command.event_id, command.trace_id, command.order_id);
}

std::string DeliveryPlanner::find_or_create_task(pqxx::work &tx, const DeliveryCommand &command) {
    const std::string task_id = uuid_v4();
    if (command.car_id.has_value()) {
        tx.exec_params(R"sql(
            insert into delivery_tasks
                (id, order_id, order_type, car_id, status, source_event_id, created_at, updated_at)
            values ($1, $2, $3, $4, 'PLANNING', $5, now(), now())
            on conflict (order_id) do nothing
        )sql", task_id, command.order_id, command.order_type, command.car_id.value(), command.event_id);
    } else {
        tx.exec_params(R"sql(
            insert into delivery_tasks
                (id, order_id, order_type, car_id, status, source_event_id, created_at, updated_at)
            values ($1, $2, $3, null, 'PLANNING', $4, now(), now())
            on conflict (order_id) do nothing
        )sql", task_id, command.order_id, command.order_type, command.event_id);
    }

    const pqxx::row row = tx.exec_params1("select id from delivery_tasks where order_id = $1", command.order_id);
    return row["id"].c_str();
}

std::optional<SlotCandidate> DeliveryPlanner::reserve_slot(
        pqxx::work &tx,
        const std::optional<std::string> &preferred_store_id) {
    pqxx::result candidates;
    if (preferred_store_id.has_value()) {
        candidates = tx.exec_params(R"sql(
            select s.id as store_id, s.code as store_code, sc.id as slot_id, sc.slot_start
            from stores s
            join store_capacity_slots sc on sc.store_id = s.id
            where s.active = true
              and s.id = $1
              and sc.slot_start > now()
              and sc.reserved < sc.capacity
            order by sc.slot_start asc
            limit 20
        )sql", preferred_store_id.value());
    } else {
        candidates = tx.exec(R"sql(
            select s.id as store_id, s.code as store_code, sc.id as slot_id, sc.slot_start
            from stores s
            join store_capacity_slots sc on sc.store_id = s.id
            where s.active = true
              and sc.slot_start > now()
              and sc.reserved < sc.capacity
            order by sc.slot_start asc, sc.reserved asc, s.code asc
            limit 20
        )sql");
    }

    for (const auto &row : candidates) {
        const std::string slot_id = row["slot_id"].c_str();
        auto updated = tx.exec_params(R"sql(
            update store_capacity_slots
            set reserved = reserved + 1,
                updated_at = now()
            where id = $1
              and reserved < capacity
        )sql", slot_id);
        if (updated.affected_rows() == 1) {
            return SlotCandidate{
                    row["store_id"].c_str(),
                    row["store_code"].c_str(),
                    slot_id,
                    row["slot_start"].c_str()
            };
        }
    }
    return std::nullopt;
}

void DeliveryPlanner::fail_task(pqxx::work &tx,
                                const std::string &task_id,
                                const DeliveryCommand &command,
                                const std::string &reason) {
    const std::string result_event_id = uuid_v4();
    tx.exec_params(R"sql(
        update delivery_tasks
        set status = 'FAILED',
            failure_reason = $1,
            result_event_id = $2,
            updated_at = now()
        where id = $3
    )sql", reason, result_event_id, task_id);

    json envelope = {
            {"eventId", result_event_id},
            {"eventType", "DELIVERY_PLANNING_FAILED"},
            {"occurredAt", utc_now()},
            {"traceId", command.trace_id},
            {"orderId", command.order_id},
            {"orderType", command.order_type},
            {"payload", {
                    {"deliveryTaskId", task_id},
                    {"reason", reason}
            }}
    };

    enqueue_outbox(tx, result_event_id, "DELIVERY_PLANNING_FAILED", command, envelope.dump());
}

void DeliveryPlanner::enqueue_ready_event(pqxx::work &tx,
                                          const DeliveryCommand &command,
                                          const std::string &task_id,
                                          const SlotCandidate &slot,
                                          const std::string &event_id) {
    json envelope = {
            {"eventId", event_id},
            {"eventType", "ORDER_READY_FOR_HANDOVER"},
            {"occurredAt", utc_now()},
            {"traceId", command.trace_id},
            {"orderId", command.order_id},
            {"orderType", command.order_type},
            {"payload", {
                    {"deliveryTaskId", task_id},
                    {"storeId", slot.store_id},
                    {"storeCode", slot.store_code},
                    {"plannedHandoverAt", slot.slot_start}
            }}
    };

    enqueue_outbox(tx, event_id, "ORDER_READY_FOR_HANDOVER", command, envelope.dump());
}

void DeliveryPlanner::enqueue_outbox(pqxx::work &tx,
                                     const std::string &event_id,
                                     const std::string &event_type,
                                     const DeliveryCommand &command,
                                     const std::string &payload) {
    tx.exec_params(R"sql(
        insert into outbox_events
            (id, event_type, topic, aggregate_id, trace_id, payload, published, created_at, updated_at)
        values ($1, $2, 'delivery.events', $3, $4, $5, false, now(), now())
        on conflict (id) do nothing
    )sql", event_id, event_type, command.order_id, command.trace_id, payload);
}

} // namespace delivery
