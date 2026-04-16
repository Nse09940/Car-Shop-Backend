package main;

import main.application.dto.*;
import main.application.port.security.CurrentUserProvider;
import main.application.service.*;
import main.domain.Money;
import main.domain.car.*;
import main.domain.configuration.ConfigType;
import main.domain.configuration.OptionSpec;
import main.domain.configuration.TransmissionOption;
import main.domain.configuration.WheelOption;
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
import main.infrastructure.repository.*;
import main.infrastructure.security.SecurityRoles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ServiceTest {

    static final CarProperty PROPS = new CarProperty(
            CarType.SEDAN, FuelType.PETROL, new Engine(150, 2000),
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

            int available = service.findAvailable(null).size();
            int bmwOnly = service.findAvailable(CarFilterRequest.byBrand("BMW")).size();
            String model = service.findById(carId).model();

            assertEquals(2, available);
            assertEquals(1, bmwOnly);
            assertEquals("320i", model);
            assertThrows(EntityNotFoundException.class, () -> service.findById(UUID.randomUUID()));
        }
    }

    @Nested
    class ConfiguratorTests {
        InMemoryCarModelRepository modelRepo;
        InMemoryWheelOptionRepository wheelRepo;
        InMemoryTransmissionOptionRepository transmissionRepo;
        InMemorySteeringOptionRepository steeringRepo;
        InMemoryInteriorOptionRepository interiorRepo;
        ConfiguratorService service;

        @BeforeEach
        void setup() {
            modelRepo = new InMemoryCarModelRepository();
            wheelRepo = new InMemoryWheelOptionRepository();
            transmissionRepo = new InMemoryTransmissionOptionRepository();
            steeringRepo = new InMemorySteeringOptionRepository();
            interiorRepo = new InMemoryInteriorOptionRepository();
            service = new ConfiguratorService(modelRepo, wheelRepo, transmissionRepo, steeringRepo, interiorRepo,
                    new DefaultCompatibilityPolicy());
        }

        @Test
        void getBaseConfiguration_returnsBasicConfig() {
            UUID modelId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            wheelRepo.save(new WheelOption(
                    new OptionSpec(UUID.randomUUID(), "Base Wheels", new Money(0), Set.of("320i"), UUID.randomUUID(), true),
                    17));

            CarConfigurationDto dto = service.getBaseConfiguration(modelId);

            assertEquals("Base Wheels", dto.selectedOptions().get(ConfigType.WHEELS));
        }

        @Test
        void buildConfiguration_valid() {
            UUID modelId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            wheelRepo.save(new WheelOption(
                    new OptionSpec(optId, "Sport Wheels", new Money(50000), Set.of("320i"), UUID.randomUUID(), false),
                    19));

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
            wheelRepo.save(new WheelOption(
                    new OptionSpec(optId, "X5 Wheels", new Money(50000), Set.of("X5"), UUID.randomUUID(), false),
                    19));

            assertThrows(IncompatibleComponentException.class,
                    () -> service.buildConfiguration(modelId, Map.of(ConfigType.WHEELS, optId)));
        }
    }

    @Nested
    class OrderTests {
        InMemoryStockOrderRepository stockRepo;
        InMemoryCustomOrderRepository customRepo;
        InMemoryCarRepository carRepo;
        InMemoryPartRepository partRepo;
        InMemoryUserRepository userRepo;
        InMemoryCarModelRepository modelRepo;
        InMemoryWheelOptionRepository wheelRepo;
        InMemoryTransmissionOptionRepository transmissionRepo;
        InMemorySteeringOptionRepository steeringRepo;
        InMemoryInteriorOptionRepository interiorRepo;
        StubCurrentUserProvider currentUserProvider;
        OrderService service;

        @BeforeEach
        void setup() {
            stockRepo = new InMemoryStockOrderRepository();
            customRepo = new InMemoryCustomOrderRepository();
            carRepo = new InMemoryCarRepository();
            partRepo = new InMemoryPartRepository();
            userRepo = new InMemoryUserRepository();
            modelRepo = new InMemoryCarModelRepository();
            wheelRepo = new InMemoryWheelOptionRepository();
            transmissionRepo = new InMemoryTransmissionOptionRepository();
            steeringRepo = new InMemorySteeringOptionRepository();
            interiorRepo = new InMemoryInteriorOptionRepository();
            currentUserProvider = new StubCurrentUserProvider();

            var configurator = new ConfiguratorService(modelRepo, wheelRepo, transmissionRepo, steeringRepo, interiorRepo,
                    new DefaultCompatibilityPolicy());
            service = new OrderService(stockRepo, customRepo, carRepo, partRepo, userRepo,
                    new RandomManagerAssignmentPolicy(new Random(42)),
                    new DefaultOrderTransitionPolicy(),
                    configurator,
                    currentUserProvider);
        }

        private User addClient() {
            User client = new User(UUID.randomUUID(), "Client", "c@m.ru", Role.CLIENT);
            userRepo.save(client);
            return client;
        }

        private User addManager() {
            User manager = new User(UUID.randomUUID(), "Mgr", "m@m.ru", Role.MANAGER);
            userRepo.save(manager);
            return manager;
        }

        @Test
        void stockOrderLifecycle() {
            User client = addClient();
            addManager();
            Car car = new Car(UUID.randomUUID(), "V1", UUID.randomUUID(), "Red", new Money(2000000), true, false);
            carRepo.save(car);
            currentUserProvider.login(client.id(), SecurityRoles.USER);

            StockOrderDto dto = service.createStockOrder(car.id());
            StockOrderStatus createdStatus = dto.status();
            boolean carAvailableAfterCreate = carRepo.findById(car.id()).orElseThrow().available();

            Car unavailable = new Car(UUID.randomUUID(), "V2", UUID.randomUUID(), "B", new Money(1), false, false);
            carRepo.save(unavailable);

            assertEquals(StockOrderStatus.CREATED, createdStatus);
            assertFalse(carAvailableAfterCreate);
            assertEquals(StockOrderStatus.MANAGER_APPROVED,
                    service.changeStockStatus(dto.id(), StockOrderStatus.MANAGER_APPROVED).status());
            assertThrows(DomainValidationException.class,
                    () -> service.changeStockStatus(dto.id(), StockOrderStatus.COMPLETED));
            assertThrows(DomainValidationException.class,
                    () -> service.createStockOrder(unavailable.id()));
        }

        @Test
        void findAllOrders_returnsOnlyCurrentUsersOrdersForUser() {
            User firstClient = addClient();
            User secondClient = new User(UUID.randomUUID(), "Client 2", "c2@m.ru", Role.CLIENT);
            userRepo.save(secondClient);
            addManager();

            Car firstCar = new Car(UUID.randomUUID(), "V10", UUID.randomUUID(), "Red", new Money(2000000), true, false);
            Car secondCar = new Car(UUID.randomUUID(), "V11", UUID.randomUUID(), "Black", new Money(2000000), true, false);
            carRepo.save(firstCar);
            carRepo.save(secondCar);

            currentUserProvider.login(firstClient.id(), SecurityRoles.USER);
            service.createStockOrder(firstCar.id());

            currentUserProvider.login(secondClient.id(), SecurityRoles.USER);
            service.createStockOrder(secondCar.id());

            currentUserProvider.login(firstClient.id(), SecurityRoles.USER);
            int userVisibleOrders = service.findAllStock().size();

            currentUserProvider.login(UUID.randomUUID(), SecurityRoles.MANAGER);
            int managerVisibleOrders = service.findAllStock().size();

            assertEquals(1, userVisibleOrders);
            assertEquals(2, managerVisibleOrders);
        }

        @Test
        void customOrderCreation() {
            User client = addClient();
            addManager();
            UUID modelId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            UUID partId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            wheelRepo.save(new WheelOption(
                    new OptionSpec(optId, "Wheels", new Money(50000), Set.of("320i"), partId, false),
                    18));
            currentUserProvider.login(client.id(), SecurityRoles.USER);

            CustomOrderDto dto = service.createCustomOrder(modelId, Map.of(ConfigType.WHEELS, optId));

            assertEquals(CustomOrderStatus.CREATED, dto.status());
            assertEquals(3050000, dto.totalPrice().rubles());
        }

        @Test
        void customOrderStatusTransitions_reserveAndReleasePart() {
            User client = addClient();
            addManager();
            UUID modelId = UUID.randomUUID();
            UUID partId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            partRepo.save(new CarPart(partId, "Wheel kit", "WK-1", new Money(10000), Set.of("320i"), ConfigType.WHEELS, 3, 0));
            wheelRepo.save(new WheelOption(
                    new OptionSpec(optId, "Wheels", new Money(50000), Set.of("320i"), partId, false),
                    18));
            currentUserProvider.login(client.id(), SecurityRoles.USER);

            CustomOrderDto created = service.createCustomOrder(modelId, Map.of(ConfigType.WHEELS, optId));

            service.changeCustomStatus(created.id(), CustomOrderStatus.WAREHOUSE_APPROVED);
            CarPart afterReserve = partRepo.findById(partId).orElseThrow();
            service.changeCustomStatus(created.id(), CustomOrderStatus.CANCELLED);
            CarPart afterCancel = partRepo.findById(partId).orElseThrow();

            assertEquals(1, afterReserve.reserved());
            assertEquals(3, afterReserve.inStock());
            assertEquals(0, afterCancel.reserved());
            assertEquals(3, afterCancel.inStock());
        }

        @Test
        void customOrderWarehouseApproval_failsWhenPartStockIsInsufficient() {
            User client = addClient();
            addManager();
            UUID modelId = UUID.randomUUID();
            UUID partId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            partRepo.save(new CarPart(partId, "Wheel kit", "WK-2", new Money(10000), Set.of("320i"), ConfigType.WHEELS, 0, 0));
            wheelRepo.save(new WheelOption(
                    new OptionSpec(optId, "Wheels", new Money(50000), Set.of("320i"), partId, false),
                    18));
            currentUserProvider.login(client.id(), SecurityRoles.USER);

            CustomOrderDto created = service.createCustomOrder(modelId, Map.of(ConfigType.WHEELS, optId));

            assertThrows(DomainValidationException.class,
                    () -> service.changeCustomStatus(created.id(), CustomOrderStatus.WAREHOUSE_APPROVED));
        }

        @Test
        void customOrderWarehouseApproval_failsWhenPartTypeDoesNotMatchOptionType() {
            User client = addClient();
            addManager();
            UUID modelId = UUID.randomUUID();
            UUID partId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            partRepo.save(new CarPart(partId, "Transmission kit", "TR-1", new Money(10000), Set.of("320i"), ConfigType.TRANSMISSION, 1, 0));
            wheelRepo.save(new WheelOption(
                    new OptionSpec(optId, "Wheels", new Money(50000), Set.of("320i"), partId, false),
                    18));
            currentUserProvider.login(client.id(), SecurityRoles.USER);

            CustomOrderDto created = service.createCustomOrder(modelId, Map.of(ConfigType.WHEELS, optId));

            assertThrows(DomainValidationException.class,
                    () -> service.changeCustomStatus(created.id(), CustomOrderStatus.WAREHOUSE_APPROVED));
        }

        @Test
        void customOrderCompletion_consumesReservedPart() {
            User client = addClient();
            addManager();
            UUID modelId = UUID.randomUUID();
            UUID partId = UUID.randomUUID();
            UUID optId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i",
                    new Money(3000000), PROPS, Set.of(ConfigType.WHEELS)));
            partRepo.save(new CarPart(partId, "Wheel kit", "WK-3", new Money(10000), Set.of("320i"), ConfigType.WHEELS, 2, 0));
            wheelRepo.save(new WheelOption(
                    new OptionSpec(optId, "Wheels", new Money(50000), Set.of("320i"), partId, false),
                    18));
            currentUserProvider.login(client.id(), SecurityRoles.USER);

            CustomOrderDto created = service.createCustomOrder(modelId, Map.of(ConfigType.WHEELS, optId));

            service.changeCustomStatus(created.id(), CustomOrderStatus.WAREHOUSE_APPROVED);
            service.changeCustomStatus(created.id(), CustomOrderStatus.AWAITING_PAYMENT);
            service.changeCustomStatus(created.id(), CustomOrderStatus.PAID);
            service.changeCustomStatus(created.id(), CustomOrderStatus.AWAITING_DELIVERY);
            service.changeCustomStatus(created.id(), CustomOrderStatus.READY_FOR_HANDOVER);
            service.changeCustomStatus(created.id(), CustomOrderStatus.COMPLETED);
            CarPart afterComplete = partRepo.findById(partId).orElseThrow();

            assertEquals(1, afterComplete.inStock());
            assertEquals(0, afterComplete.reserved());
        }
    }

    @Nested
    class TestDriveTests {
        InMemoryTestDriveRepository tdRepo;
        InMemoryCarRepository carRepo;
        InMemoryCarModelRepository modelRepo;
        InMemoryUserRepository userRepo;
        StubCurrentUserProvider currentUserProvider;
        TestDriveService service;

        @BeforeEach
        void setup() {
            tdRepo = new InMemoryTestDriveRepository();
            carRepo = new InMemoryCarRepository();
            modelRepo = new InMemoryCarModelRepository();
            userRepo = new InMemoryUserRepository();
            currentUserProvider = new StubCurrentUserProvider();
            service = new TestDriveService(tdRepo, carRepo, modelRepo, userRepo, currentUserProvider);
        }

        @Test
        void testDriveFullCycle() {
            User client = new User(UUID.randomUUID(), "Client", "c@m.ru", Role.CLIENT);
            userRepo.save(client);
            UUID modelId = UUID.randomUUID();
            modelRepo.save(new CarModel(modelId, "BMW", "320i", new Money(3000000), PROPS, Set.of()));
            Car car = new Car(UUID.randomUUID(), "V1", modelId, "Red", new Money(3000000), true, false);
            carRepo.save(car);
            currentUserProvider.login(client.id(), SecurityRoles.USER);

            service.addCarToTestDriveList(car.id());
            boolean inTestDriveList = carRepo.findById(car.id()).orElseThrow().availableForTestDrive();
            int testDriveCarsCount = service.getTestDriveCars().size();
            TestDriveDto dto = service.createRequest(car.id(), LocalDateTime.now().plusDays(1));
            User manager = new User(UUID.randomUUID(), "Mgr", "m@m.ru", Role.MANAGER);
            userRepo.save(manager);
            service.removeCarFromTestDriveList(car.id());
            boolean inTestDriveListAfterRemove = carRepo.findById(car.id()).orElseThrow().availableForTestDrive();

            assertTrue(inTestDriveList);
            assertEquals(1, testDriveCarsCount);
            assertEquals(client.id(), dto.customerId());
            currentUserProvider.login(manager.id(), SecurityRoles.MANAGER);
            assertThrows(DomainValidationException.class,
                    () -> service.createRequest(car.id(), LocalDateTime.now().plusDays(1)));
            assertFalse(inTestDriveListAfterRemove);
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
            PartDto input = new PartDto(null, "Brake", "BBBB", new Money(5000), Set.of("320i"), ConfigType.WHEELS);

            PartDto created = service.create(input);
            String createdName = service.findById(created.id()).name();
            String updatedName = service.update(created.id(),
                    new PartDto(created.id(), "Brake v2", "BBBB", new Money(6000), Set.of("320i"), ConfigType.WHEELS)).name();
            service.create(new PartDto(null, "F", "F1", new Money(1), Set.of(), ConfigType.STEERING));
            int allCount = service.findAll().size();
            service.delete(created.id());

            assertNotNull(created.id());
            assertEquals("Brake", createdName);
            assertEquals("Brake v2", updatedName);
            assertEquals(2, allCount);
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
        InMemoryWheelOptionRepository wheelRepo;
        InMemoryTransmissionOptionRepository transmissionRepo;
        InMemorySteeringOptionRepository steeringRepo;
        InMemoryInteriorOptionRepository interiorRepo;
        InMemoryStockOrderRepository stockRepo;
        InMemoryCustomOrderRepository customRepo;
        InMemoryTestDriveRepository tdRepo;

        @BeforeEach
        void setup() {
            modelRepo = new InMemoryCarModelRepository();
            carRepo = new InMemoryCarRepository();
            partRepo = new InMemoryPartRepository();
            userRepo = new InMemoryUserRepository();
            wheelRepo = new InMemoryWheelOptionRepository();
            transmissionRepo = new InMemoryTransmissionOptionRepository();
            steeringRepo = new InMemorySteeringOptionRepository();
            interiorRepo = new InMemoryInteriorOptionRepository();
            stockRepo = new InMemoryStockOrderRepository();
            customRepo = new InMemoryCustomOrderRepository();
            tdRepo = new InMemoryTestDriveRepository();
            service = new SystemAdminService(modelRepo, carRepo, partRepo, userRepo,
                    wheelRepo, transmissionRepo, steeringRepo, interiorRepo,
                    stockRepo, customRepo, tdRepo);
        }

        @Test
        void crudEntities() {
            CarModel model = new CarModel(UUID.randomUUID(), "BMW", "320i", new Money(3000000), PROPS, Set.of());

            service.saveCarModel(model);
            assertEquals(1, service.listCarModels().size());
            service.deleteCarModel(model.id());
            assertTrue(service.listCarModels().isEmpty());

            User user = new User(UUID.randomUUID(), "Test", "t@m.ru", Role.CLIENT);
            service.saveUser(user);
            assertEquals(1, service.listUsers().size());
            service.deleteUser(user.id());

            UUID partId = UUID.randomUUID();
            service.savePart(new CarPart(partId, "Wheel kit", "WK-5", new Money(10000), Set.of("320i"), ConfigType.WHEELS));
            WheelOption option = new WheelOption(
                    new OptionSpec(UUID.randomUUID(), "Wheels", new Money(10000), Set.of("320i"), partId, false),
                    18);
            service.saveWheelOption(option);
            assertEquals(1, service.listWheelOptions().size());
            service.deleteWheelOption(option.spec().id());
            assertTrue(service.listWheelOptions().isEmpty());
        }

        @Test
        void saveTransmissionOption_rejectsPartWithWrongType() {
            UUID partId = UUID.randomUUID();
            service.savePart(new CarPart(partId, "Wheel kit", "WK-4", new Money(10000), Set.of("320i"), ConfigType.WHEELS));
            TransmissionOption transmission = new TransmissionOption(
                    new OptionSpec(UUID.randomUUID(), "MT 6", new Money(0), Set.of("320i"), partId, false),
                    TransmissionType.MANUAL);

            assertThrows(DomainValidationException.class, () -> service.saveTransmissionOption(transmission));
        }
    }

    static final class StubCurrentUserProvider implements CurrentUserProvider {
        private UUID currentUserId = UUID.randomUUID();
        private final Set<String> roles = new HashSet<>();

        void login(UUID userId, String... roles) {
            this.currentUserId = userId;
            this.roles.clear();
            this.roles.addAll(Set.of(roles));
        }

        @Override
        public UUID currentUserId() {
            return currentUserId;
        }

        @Override
        public boolean hasRole(String role) {
            return roles.contains(role);
        }

        @Override
        public boolean hasAnyRole(String... roles) {
            for (String role : roles) {
                if (hasRole(role)) {
                    return true;
                }
            }
            return false;
        }
    }
}
