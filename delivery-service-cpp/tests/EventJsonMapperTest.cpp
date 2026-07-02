#include "messaging/EventJsonMapper.h"

#include <gtest/gtest.h>

namespace delivery {

TEST(EventJsonMapperTest, ParsesDeliveryPlanningRequestedWithOptionalFields) {
    auto command = parse_delivery_command(R"json(
        {
          "eventId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
          "eventType": "DELIVERY_PLANNING_REQUESTED",
          "occurredAt": "2026-07-01T12:00:00Z",
          "traceId": "trace-123",
          "orderId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
          "orderType": "STOCK",
          "payload": {
            "carId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
            "preferredStoreId": "dddddddd-dddd-dddd-dddd-dddddddddddd"
          }
        }
    )json");

    ASSERT_TRUE(command.has_value());
    EXPECT_EQ("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", command->event_id);
    EXPECT_EQ("trace-123", command->trace_id);
    EXPECT_EQ("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb", command->order_id);
    EXPECT_EQ("STOCK", command->order_type);
    ASSERT_TRUE(command->car_id.has_value());
    EXPECT_EQ("cccccccc-cccc-cccc-cccc-cccccccccccc", command->car_id.value());
    ASSERT_TRUE(command->preferred_store_id.has_value());
    EXPECT_EQ("dddddddd-dddd-dddd-dddd-dddddddddddd", command->preferred_store_id.value());
}

TEST(EventJsonMapperTest, ParsesDeliveryPlanningRequestedWithNullPayloadFields) {
    auto command = parse_delivery_command(R"json(
        {
          "eventId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
          "eventType": "DELIVERY_PLANNING_REQUESTED",
          "traceId": "trace-123",
          "orderId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
          "orderType": "CUSTOM",
          "payload": {
            "carId": null,
            "preferredStoreId": null
          }
        }
    )json");

    ASSERT_TRUE(command.has_value());
    EXPECT_EQ("CUSTOM", command->order_type);
    EXPECT_FALSE(command->car_id.has_value());
    EXPECT_FALSE(command->preferred_store_id.has_value());
}

TEST(EventJsonMapperTest, IgnoresOtherEventTypes) {
    auto command = parse_delivery_command(R"json(
        {
          "eventId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
          "eventType": "ORDER_READY_FOR_HANDOVER",
          "traceId": "trace-123",
          "orderId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
          "orderType": "STOCK",
          "payload": null
        }
    )json");

    EXPECT_FALSE(command.has_value());
}

} // namespace delivery
