package main;

import main.application.dto.*;
import main.application.service.*;
import main.domain.car.*;
import main.infrastructure.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import main.domain.Money;
import main.domain.configuration.ComponentOption;
import main.domain.configuration.ConfigType;
import main.domain.exception.DomainValidationException;
import main.domain.exception.EntityNotFoundException;
import main.domain.exception.IncompatibleComponentException;
import main.domain.order.CustomOrderStatus;
import main.domain.order.StockOrderStatus;
import main.domain.user.Role;
import main.domain.user.User;
import main.infrastructure.policy.DefaultCompatibilityPolicy;
import main.infrastructure.policy.DefaultOrderTransitionPolicy;
import main.infrastructure.policy.RandomManagerAssignmentPolicy;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ServiceTest {

    static final CarProperty PROPS = new CarProperty(
            CarType.SEDAN, FuelType.PETROL, 150, 2000,
            TransmissionType.AUTOMATIC, DriveType.FRONT);

    @Nested
    class CatalogTests {
        InMemoryCarRepository carRepo;
        InMemoryCarModelRepository modelRepo;
        CarCatalogService service;

        @BeforeEach
        void setup() {
            carRepo = new InMemoryCarRepository();
            modelRepo = new InMemoryCarModelRepository();
            service = new CarCatalogService(carRepo, modelRepo);
        }

        @Test
        void findAvailableAndById() {
            
            UUID m1 = UUID.randomUUID();
            UUID m2 = UUID.randomUUID();
            modelRepo.save(new CarModel(m1, "BMW", "320i", new Money(3000000), PROPS, Set.of()));
            modelRepo.save(new CarModel(m2, "Audi", "A4", new Money(2500000), PROPS, Set.of()));
            UUID carId = UUID.randomUUID();
            carRepo.save(new Car(carId, "V1", m1, "Red", new Money(3000000), true, false));
            carRepo.save(new Car(UUID.randomUUID(), "V2", m2, "Blue", new Money(2500000), true, false));
            carRepo.save(new Car(UUID.randomUUID(), "V3", m1, "Black", new Money(3100000), false, false));

            
            assertEquals(2, service.findAvailable(null).size());
            assertEquals(1, service.findAvailable(CarFilterRequest.byBrand("BMW")).size());
            assertEquals("320i", service.findById(carId).model());
            assertThrows(EntityNotFoundException.class, () -> service.findById(UUID.randomUUID()));
        }
    }

    @Nested
    class ConfiguratorTests {
        InMemoryCarModelRepository modelRepo;
        InMemoryComponentOptionRepository optionRepo;
        ConfiguratorService service;

        @BeforeEach
        void setup() {
            modelRepo = new InMemoryCarModelRepository();
            optionRepo = new InMemoryComponentOptionRepository();
            service = new ConfiguratorService(modelRepo, optionRepo, new DefaultCompatibilityPolicy());
        }

        @Test
        void getBaseConfiguration_returnsBasicConfig() {
            UUID modelId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            optionRepo.save(new ComponentOption(UUID.randomUUID(), ConfigType.WHEELS,
                    "Base Wheels", new Money(0), Set.of("320i"), true));
            CarConfigurationDto dto = service.getBaseConfiguration(modelId);
            assertEquals("Base Wheels", dto.selectedOptions().get(ConfigType.WHEELS));
        }

        @Test
        void buildConfiguration_valid() {
            
            UUID modelId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            optionRepo.save(new ComponentOption(optId, ConfigType.WHEELS,
                    "Sport Wheels", new Money(50000), Set.of("320i"), false));

            
            ConfigurationPriceDto result = service.buildConfiguration(modelId,
                    Map.of(ConfigType.WHEELS, optId));
            assertEquals(3050000, result.totalPrice().rubles());
        }

        @Test
        void buildConfiguration_incompatibleOptionThrows() {
            UUID modelId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            optionRepo.save(new ComponentOption(optId, ConfigType.WHEELS,
                    "X5 Wheels", new Money(50000), Set.of("X5"), false));

            assertThrows(IncompatibleComponentException.class,
                    () -> service.buildConfiguration(modelId, Map.of(ConfigType.WHEELS, optId)));
        }
    }

    @Nested
    class OrderTests {
        InMemoryStockOrderRepository stockRepo;
        InMemoryCustomOrderRepository customRepo;
        InMemoryCarRepository carRepo;
        InMemoryUserRepository userRepo;
        InMemoryCarModelRepository modelRepo;
        InMemoryComponentOptionRepository optionRepo;
        OrderService service;

        @BeforeEach
        void setup() {
            stockRepo = new InMemoryStockOrderRepository();
            customRepo = new InMemoryCustomOrderRepository();
            carRepo = new InMemoryCarRepository();
            userRepo = new InMemoryUserRepository();
            modelRepo = new InMemoryCarModelRepository();
            optionRepo = new InMemoryComponentOptionRepository();

            var configurator = new ConfiguratorService(modelRepo, optionRepo, new DefaultCompatibilityPolicy());
            service = new OrderService(stockRepo, customRepo, carRepo, userRepo,
                    new RandomManagerAssignmentPolicy(new Random(42)),
                    new DefaultOrderTransitionPolicy(),
                    configurator);
        }

        private User addClient() {
            User c = new User(UUID.randomUUID(), "Client", "c@m.ru", Role.CLIENT);
            userRepo.save(c);
            return c;
        }

        private User addManager() {
            User m = new User(UUID.randomUUID(), "Mgr", "m@m.ru", Role.MANAGER);
            userRepo.save(m);
            return m;
        }

        @Test
        void stockOrderLifecycle() {
            
            User client = addClient();
            addManager();
            Car car = new Car(UUID.randomUUID(), "V1", UUID.randomUUID(), "Red", new Money(2000000), true, false);
            carRepo.save(car);

            
            StockOrderDto dto = service.createStockOrder(client.id(), car.id());
            assertEquals(StockOrderStatus.CREATED, dto.status());
            assertFalse(carRepo.findById(car.id()).orElseThrow().available());

            
            assertEquals(StockOrderStatus.MANAGER_APPROVED,
                    service.changeStockStatus(dto.id(), StockOrderStatus.MANAGER_APPROVED).status());
            assertThrows(DomainValidationException.class,
                    () -> service.changeStockStatus(dto.id(), StockOrderStatus.COMPLETED));

            
            Car unavailable = new Car(UUID.randomUUID(), "V2", UUID.randomUUID(), "B", new Money(1), false, false);
            carRepo.save(unavailable);
            assertThrows(DomainValidationException.class,
                    () -> service.createStockOrder(client.id(), unavailable.id()));
        }

        @Test
        void customOrderCreation() {
            User client = addClient();
            addManager();
            UUID modelId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            optionRepo.save(new ComponentOption(optId, ConfigType.WHEELS,
                    "Wheels", new Money(50000), Set.of("320i"), false));
            CustomOrderDto dto = service.createCustomOrder(client.id(), modelId,
                    Map.of(ConfigType.WHEELS, optId));
            assertEquals(CustomOrderStatus.CREATED, dto.status());
            assertEquals(3050000, dto.totalPrice().rubles());
        }
    }

    @Nested
    class TestDriveTests {
        InMemoryTestDriveRepository tdRepo;
        InMemoryCarRepository carRepo;
        InMemoryCarModelRepository modelRepo;
        InMemoryUserRepository userRepo;
        TestDriveService service;

        @BeforeEach
        void setup() {
            tdRepo = new InMemoryTestDriveRepository();
            carRepo = new InMemoryCarRepository();
            modelRepo = new InMemoryCarModelRepository();
            userRepo = new InMemoryUserRepository();
            service = new TestDriveService(tdRepo, carRepo, modelRepo, userRepo);
        }

        @Test
        void testDriveFullCycle() {
            
            User client = new User(UUID.randomUUID(), "Client", "c@m.ru", Role.CLIENT);
            userRepo.save(client);
            UUID modelId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i", new Money(3000000), PROPS, Set.of()));
            Car car = new Car(UUID.randomUUID(), "V1", modelId, "Red", new Money(3000000), true, false);
            carRepo.save(car);

            
            service.addCarToTestDriveList(car.id());
            assertTrue(carRepo.findById(car.id()).orElseThrow().availableForTestDrive());
            assertEquals(1, service.getTestDriveCars().size());

            
            TestDriveDto dto = service.createRequest(client.id(), car.id(), LocalDateTime.now().plusDays(1));
            assertEquals(client.id(), dto.customerId());

            
            User mgr = new User(UUID.randomUUID(), "Mgr", "m@m.ru", Role.MANAGER);
            userRepo.save(mgr);
            assertThrows(DomainValidationException.class,
                    () -> service.createRequest(mgr.id(), car.id(), LocalDateTime.now().plusDays(1)));

            
            service.removeCarFromTestDriveList(car.id());
            assertFalse(carRepo.findById(car.id()).orElseThrow().availableForTestDrive());
        }
    }

    @Nested
    class PartTests {
        InMemoryPartRepository partRepo;
        PartService service;

        @BeforeEach
        void setup() {
            partRepo = new InMemoryPartRepository();
            service = new PartService(partRepo);
        }

        @Test
        void partFullCrud() {
            PartDto created = service.create(new PartDto(null, "Brake", "BBBB", new Money(5000), Set.of("320i")));
            assertNotNull(created.id());
            assertEquals("Brake", service.findById(created.id()).name());
            assertEquals("Brake v2", service.update(created.id(),
                    new PartDto(created.id(), "Brake v2", "BBBB", new Money(6000), Set.of("320i"))).name());
            service.create(new PartDto(null, "F", "F1", new Money(1), Set.of()));
            assertEquals(2, service.findAll().size());
            service.delete(created.id());
            assertThrows(EntityNotFoundException.class, () -> service.findById(created.id()));
        }
    }

    @Nested
    class SystemAdminTests {
        SystemAdminService service;
        InMemoryCarModelRepository modelRepo;
        InMemoryCarRepository carRepo;
        InMemoryPartRepository partRepo;
        InMemoryUserRepository userRepo;
        InMemoryComponentOptionRepository optionRepo;
        InMemoryStockOrderRepository stockRepo;
        InMemoryCustomOrderRepository customRepo;
        InMemoryTestDriveRepository tdRepo;

        @BeforeEach
        void setup() {
            modelRepo = new InMemoryCarModelRepository();
            carRepo = new InMemoryCarRepository();
            partRepo = new InMemoryPartRepository();
            userRepo = new InMemoryUserRepository();
            optionRepo = new InMemoryComponentOptionRepository();
            stockRepo = new InMemoryStockOrderRepository();
            customRepo = new InMemoryCustomOrderRepository();
            tdRepo = new InMemoryTestDriveRepository();
            service = new SystemAdminService(modelRepo, carRepo, partRepo, userRepo,
                    optionRepo, stockRepo, customRepo, tdRepo);
        }

        @Test
        void crudEntities() {
            CarModel m = new CarModel(UUID.randomUUID(), "BMW", "320i", new Money(3000000), PROPS, Set.of());
            service.saveCarModel(m);
            assertEquals(1, service.listCarModels().size());
            service.deleteCarModel(m.id());
            assertTrue(service.listCarModels().isEmpty());

            User u = new User(UUID.randomUUID(), "Test", "t@m.ru", Role.CLIENT);
            service.saveUser(u);
            assertEquals(1, service.listUsers().size());
            service.deleteUser(u.id());

            ComponentOption opt = new ComponentOption(UUID.randomUUID(), ConfigType.WHEELS,
                    "Wheels", new Money(10000), Set.of("320i"), false);
            service.saveComponentOption(opt);
            assertEquals(1, service.listComponentOptions().size());
            service.deleteComponentOption(opt.id());
            assertTrue(service.listComponentOptions().isEmpty());
        }
    }
}
