package main;

import main.domain.car.*;
import main.domain.order.CustomCarOrder;
import main.domain.order.CustomOrderStatus;
import main.domain.order.StockCarOrder;
import main.domain.order.StockOrderStatus;
import main.infrastructure.repository.*;
import org.junit.jupiter.api.Test;
import main.domain.Money;
import main.domain.TestDriveRequest;
import main.domain.configuration.CarConfiguration;
import main.domain.configuration.ComponentOption;
import main.domain.configuration.ConfigType;
import main.domain.user.Role;
import main.domain.user.User;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryTest {

    static final CarProperty PROPS = new CarProperty(
            CarType.SEDAN, FuelType.PETROL, 150, 2000,
            TransmissionType.AUTOMATIC, DriveType.FRONT);

    @Test
    void simpleRepos_saveFindDelete() {
        
        var modelRepo = new InMemoryCarModelRepository();
        CarModel m = new CarModel(UUID.randomUUID(), "BMW", "320i", new Money(3000000), PROPS, Set.of());
        modelRepo.save(m);
        assertTrue(modelRepo.findById(m.id()).isPresent());
        modelRepo.deleteById(m.id());
        assertTrue(modelRepo.findAll().isEmpty());

        
        var carRepo = new InMemoryCarRepository();
        Car car = new Car(UUID.randomUUID(), "VIN-001", UUID.randomUUID(), "Red", new Money(2000000), true, false);
        carRepo.save(car);
        assertTrue(carRepo.findByVin("VIN-001").isPresent());
        assertTrue(carRepo.findByVin("MISSING").isEmpty());
        carRepo.deleteById(car.id());
        assertTrue(carRepo.findAll().isEmpty());

        
        var partRepo = new InMemoryPartRepository();
        CarPart part = new CarPart(UUID.randomUUID(), "Brake", "BBBB", new Money(5000), Set.of("320i"));
        partRepo.save(part);
        assertEquals("Brake", partRepo.findById(part.id()).orElseThrow().name());
        partRepo.deleteById(part.id());
        assertTrue(partRepo.findAll().isEmpty());

        
        var userRepo = new InMemoryUserRepository();
        userRepo.save(new User(UUID.randomUUID(), "Client", "c@m.ru", Role.CLIENT));
        userRepo.save(new User(UUID.randomUUID(), "Mgr", "m@m.ru", Role.MANAGER));
        assertEquals(1, userRepo.findByRole(Role.MANAGER).size());
    }

    @Test
    void optionRepo_findByNodeTypeBaseAndDelete() {
        var repo = new InMemoryComponentOptionRepository();
        ComponentOption base = new ComponentOption(UUID.randomUUID(), ConfigType.WHEELS,
                "Base Wheels", new Money(0), Set.of("320i"), true);
        ComponentOption premium = new ComponentOption(UUID.randomUUID(), ConfigType.WHEELS,
                "Premium Wheels", new Money(50000), Set.of("320i"), false);
        repo.save(base);
        repo.save(premium);
        assertEquals(2, repo.findByNodeTypeAndModelCode(ConfigType.WHEELS, "320i").size());
        assertEquals(0, repo.findByNodeTypeAndModelCode(ConfigType.INTERIOR, "320i").size());
        assertTrue(repo.findBaseByNodeTypeAndModelCode(ConfigType.WHEELS, "320i").isPresent());
        assertTrue(repo.findBaseByNodeTypeAndModelCode(ConfigType.WHEELS, "X5").isEmpty());
        repo.deleteById(base.id());
        assertEquals(1, repo.findAll().size());
    }

    @Test
    void orderAndTestDriveRepos_saveFindDelete() {
        
        var stockRepo = new InMemoryStockOrderRepository();
        StockCarOrder stockOrder = new StockCarOrder(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), LocalDateTime.now(), UUID.randomUUID(), StockOrderStatus.CREATED);
        stockRepo.save(stockOrder);
        assertTrue(stockRepo.findById(stockOrder.id()).isPresent());
        stockRepo.deleteById(stockOrder.id());
        assertTrue(stockRepo.findAll().isEmpty());

        
        var customRepo = new InMemoryCustomOrderRepository();
        CustomCarOrder customOrder = new CustomCarOrder(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), LocalDateTime.now(), UUID.randomUUID(),
                new CarConfiguration(Map.of()), new Money(3000000), CustomOrderStatus.CREATED);
        customRepo.save(customOrder);
        assertTrue(customRepo.findById(customOrder.id()).isPresent());
        customRepo.deleteById(customOrder.id());
        assertTrue(customRepo.findAll().isEmpty());

        
        var tdRepo = new InMemoryTestDriveRepository();
        TestDriveRequest req = new TestDriveRequest(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), LocalDateTime.now().plusDays(1));
        tdRepo.save(req);
        assertTrue(tdRepo.findById(req.id()).isPresent());
        tdRepo.deleteById(req.id());
        assertTrue(tdRepo.findAll().isEmpty());
    }
}
