package contracts.events;

import java.util.UUID;

public record DeliveryPlanningFailedPayload(
        UUID deliveryTaskId,
        String reason) {
}
