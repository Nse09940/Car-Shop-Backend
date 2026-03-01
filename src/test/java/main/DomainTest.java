package main;

import main.domain.car.*;
import main.domain.configuration.CarConfiguration;
import main.domain.configuration.ComponentOption;
import main.domain.configuration.ConfigType;
import main.domain.order.CustomCarOrder;
import main.domain.order.CustomOrderStatus;
import main.domain.order.StockCarOrder;
import main.domain.order.StockOrderStatus;
import org.junit.jupiter.api.Test;
import main.domain.Money;
import main.domain.exception.DomainValidationException;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DomainTest {

    static final CarProperty PROPS = new CarProperty(
            CarType.SEDAN, FuelType.PETROL, 150, 2000,
            TransmissionType.AUTOMATIC, DriveType.FRONT);

    @Test
    void carAndRelatedEntities() {
        
        Money a = new Money(300);
        assertEquals(400, a.add(new Money(100)).rubles());
        assertEquals(200, a.subtract(new Money(100)).rubles());
        assertEquals("Money[rubles=300]", a.toString());

        
        Car car = new Car(UUID.randomUUID(), "VIN-1", UUID.randomUUID(), "Red", new Money(1000000), true, false);
        assertFalse(car.withAvailable(false).available());
        assertTrue(car.withAvailableForTestDrive(true).availableForTestDrive());

        
        assertThrows(DomainValidationException.class,
                () -> new CarProperty(CarType.SEDAN, FuelType.PETROL, 0, 2000,
                        TransmissionType.AUTOMATIC, DriveType.FRONT));

        
        CarModel m = new CarModel(UUID.randomUUID(), "BMW", "320i",
                new Money(3000000), PROPS, Set.of(ConfigType.WHEELS));
        assertEquals("BMW", m.brand());

        
        CarPart part = new CarPart(UUID.randomUUID(), "Brake", "BP-1", new Money(5000), Set.of("320i"));
        assertEquals("Brake", part.name());

        
        ComponentOption opt = new ComponentOption(UUID.randomUUID(), ConfigType.WHEELS,
                "M-Sport", new Money(95000), Set.of("320i"), false);
        assertTrue(opt.isCompatibleWith("320i"));
        assertFalse(opt.isCompatibleWith("X5"));
    }

    @Test
    void configurationAndOrders() {
        
        ComponentOption w = new ComponentOption(UUID.randomUUID(), ConfigType.WHEELS,
                "W", new Money(95000), Set.of("320i"), true);
        Map<ConfigType, ComponentOption> map = new EnumMap<>(ConfigType.class);
        map.put(ConfigType.WHEELS, w);
        CarConfiguration cfg = new CarConfiguration(map);
        assertEquals(95000, cfg.totalSurcharge().rubles());
        assertDoesNotThrow(() -> cfg.validateRequiredNodes(Set.of(ConfigType.WHEELS)));
        assertThrows(DomainValidationException.class,
                () -> cfg.validateRequiredNodes(Set.of(ConfigType.WHEELS, ConfigType.STEERING)));

        
        StockCarOrder stock = new StockCarOrder(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), LocalDateTime.now(), UUID.randomUUID(), StockOrderStatus.CREATED);
        stock.setStatus(StockOrderStatus.MANAGER_APPROVED);
        assertEquals(StockOrderStatus.MANAGER_APPROVED, stock.status());

        
        CustomCarOrder custom = new CustomCarOrder(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), LocalDateTime.now(), UUID.randomUUID(),
                new CarConfiguration(Map.of()), new Money(3000000), CustomOrderStatus.CREATED);
        assertEquals(3000000, custom.totalPrice().rubles());
    }
}
