package main;

import main.domain.car.*;
import main.domain.order.CustomCarOrder;
import main.domain.order.CustomOrderStatus;
import main.domain.order.StockCarOrder;
import main.domain.order.StockOrderStatus;
import org.junit.jupiter.api.Test;
import main.application.mapper.AppMapper;
import main.domain.Money;
import main.domain.TestDriveRequest;
import main.domain.configuration.CarConfiguration;
import main.domain.configuration.ComponentOption;
import main.domain.configuration.ConfigType;
import main.domain.exception.DomainValidationException;
import main.domain.user.Role;
import main.domain.user.User;
import main.infrastructure.policy.DefaultCompatibilityPolicy;
import main.infrastructure.policy.DefaultOrderTransitionPolicy;
import main.infrastructure.policy.RandomManagerAssignmentPolicy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PolicyAndMapperTest {

    @Test
    void compatibilityPolicy_allCases() {
        var policy = new DefaultCompatibilityPolicy();
        ComponentOption opt = new ComponentOption(UUID.randomUUID(), ConfigType.WHEELS,
                "19'' M-Sport", new Money(95000), Set.of("320i", "330i"), false);
        assertTrue(policy.isCompatible("320i", opt));
        assertFalse(policy.isCompatible("X5", opt));
        assertFalse(policy.isCompatible("320i", null));
    }

    @Test
    void orderTransitionPolicy_allCases() {
        var policy = new DefaultOrderTransitionPolicy();
        assertTrue(policy.canTransition(StockOrderStatus.CREATED, StockOrderStatus.MANAGER_APPROVED));
        assertTrue(policy.canTransition(StockOrderStatus.CREATED, StockOrderStatus.CANCELLED));
        assertFalse(policy.canTransition(StockOrderStatus.CREATED, StockOrderStatus.PAID));
        assertFalse(policy.canTransition(StockOrderStatus.COMPLETED, StockOrderStatus.CREATED));
        assertTrue(policy.canTransition(CustomOrderStatus.CREATED, CustomOrderStatus.WAREHOUSE_APPROVED));
        assertFalse(policy.canTransition(CustomOrderStatus.CREATED, CustomOrderStatus.COMPLETED));
    }

    @Test
    void managerAssignment_allCases() {
        var policy = new RandomManagerAssignmentPolicy(new Random(42));
        User m = new User(UUID.randomUUID(), "Mgr", "m@m.ru", Role.MANAGER);
        assertEquals(m, policy.assignManager(List.of(m)));
        assertThrows(DomainValidationException.class, () -> policy.assignManager(List.of()));
        assertThrows(DomainValidationException.class, () -> policy.assignManager(null));
    }

    static final CarProperty PROPS = new CarProperty(
            CarType.SEDAN, FuelType.PETROL, 150, 2000,
            TransmissionType.AUTOMATIC, DriveType.FRONT);

    @Test
    void mapper_allDtoConversions() {
        UUID modelId = UUID.randomUUID();
        CarModel model = new CarModel(modelId, "BMW", "320i", new Money(3000000), PROPS, Set.of());
        Car car = new Car(UUID.randomUUID(), "VIN-1", modelId, "Red", new Money(3500000), true, false);
        assertEquals("BMW", AppMapper.toDto(car, model).brand());

        StockCarOrder stockOrder = new StockCarOrder(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), LocalDateTime.now(), UUID.randomUUID(), StockOrderStatus.CREATED);
        assertEquals(stockOrder.id(), AppMapper.toDto(stockOrder).id());
        CustomCarOrder customOrder = new CustomCarOrder(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), LocalDateTime.now(), UUID.randomUUID(),
                new CarConfiguration(Map.of()), new Money(4000000), CustomOrderStatus.CREATED);
        assertEquals(4000000, AppMapper.toDto(customOrder).totalPrice().rubles());
        TestDriveRequest req = new TestDriveRequest(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), LocalDateTime.now().plusDays(2));
        assertEquals(req.customerId(), AppMapper.toDto(req).customerId());

        var part = new CarPart(UUID.randomUUID(), "Brake", "BBBB", new Money(5000), Set.of("320i"));
        var back = AppMapper.toDomain(AppMapper.toDto(part));
        assertEquals(part.id(), back.id());
    }
}
