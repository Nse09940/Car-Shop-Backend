#pragma once

#include "domain/DeliveryCommand.h"
#include "domain/SlotCandidate.h"
#include "persistence/Database.h"

#include <optional>
#include <string>

namespace delivery {

class DeliveryPlanner {
public:
    explicit DeliveryPlanner(Database database);

    void process(const DeliveryCommand &command) const;

private:
    static bool is_processed(pqxx::work &tx, const std::string &event_id);

    static void mark_processed(pqxx::work &tx, const DeliveryCommand &command);

    static std::string find_or_create_task(pqxx::work &tx, const DeliveryCommand &command);

    static std::optional<SlotCandidate> reserve_slot(pqxx::work &tx, const std::optional<std::string> &preferred_store_id);

    static void fail_task(pqxx::work &tx,
                          const std::string &task_id,
                          const DeliveryCommand &command,
                          const std::string &reason);

    static void enqueue_ready_event(pqxx::work &tx,
                                    const DeliveryCommand &command,
                                    const std::string &task_id,
                                    const SlotCandidate &slot,
                                    const std::string &event_id);

    static void enqueue_outbox(pqxx::work &tx,
                               const std::string &event_id,
                               const std::string &event_type,
                               const DeliveryCommand &command,
                               const std::string &payload);

    Database database_;
};

} // namespace delivery
