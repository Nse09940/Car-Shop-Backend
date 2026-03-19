package main.application.service;

import main.application.dto.CustomOrderDto;
import main.application.dto.StockOrderDto;
import main.application.mapper.AppMapper;
import main.application.port.policy.ManagerAssignmentPolicy;
import main.application.port.policy.OrderTransitionPolicy;
import main.application.port.repository.CarRepository;
import main.application.port.repository.CustomOrderRepository;
import main.application.port.repository.StockOrderRepository;
import main.application.port.repository.UserRepository;
import main.domain.exception.DomainValidationException;
import main.domain.exception.EntityNotFoundException;
import main.domain.car.Car;
import main.domain.order.CustomCarOrder;
import main.domain.order.CustomOrderStatus;
import main.domain.order.StockCarOrder;
import main.domain.order.StockOrderStatus;
import main.domain.configuration.ConfigType;
import main.domain.user.Role;
import main.domain.user.User;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class OrderService {
    private final StockOrderRepository stockOrderRepository;
    private final CustomOrderRepository customOrderRepository;
    private final CarRepository carRepository;
    private final UserRepository userRepository;
    private final ManagerAssignmentPolicy managerAssignmentPolicy;
    private final OrderTransitionPolicy orderTransitionPolicy;
    private final ConfiguratorService configuratorService;

    public OrderService(
            StockOrderRepository stockOrderRepository,
            CustomOrderRepository customOrderRepository,
            CarRepository carRepository,
            UserRepository userRepository,
            ManagerAssignmentPolicy managerAssignmentPolicy,
            OrderTransitionPolicy orderTransitionPolicy,
            ConfiguratorService configuratorService) {
        this.stockOrderRepository = Objects.requireNonNull(stockOrderRepository, "stockOrderRepository is required");
        this.customOrderRepository = Objects.requireNonNull(customOrderRepository, "customOrderRepository is required");
        this.carRepository = Objects.requireNonNull(carRepository, "carRepository is required");
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository is required");
        this.managerAssignmentPolicy = Objects.requireNonNull(managerAssignmentPolicy, "managerAssignmentPolicy is required");
        this.orderTransitionPolicy = Objects.requireNonNull(orderTransitionPolicy, "orderTransitionPolicy is required");
        this.configuratorService = Objects.requireNonNull(configuratorService, "configuratorService is required");
    }

    public StockOrderDto createStockOrder(UUID customerId, UUID carId) {
        User customer = getValidatedClient(customerId);
        Car car = carRepository.findById(carId)
                .orElseThrow(() -> new EntityNotFoundException("Car not found"));
        if (!car.available()) {
            throw new DomainValidationException("Car is not available");
        }
        User assignedManager = assignManager();

        StockCarOrder order = new StockCarOrder(
                UUID.randomUUID(),
                customer.id(),
                assignedManager.id(),
                LocalDateTime.now(),
                car.id(),
                StockOrderStatus.CREATED);

        carRepository.save(car.withAvailable(false));
        stockOrderRepository.save(order);
        return AppMapper.toDto(order);
    }

    public StockOrderDto changeStockStatus(UUID orderId, StockOrderStatus newStatus) {
        StockCarOrder order = stockOrderRepository.findById(orderId)
                .orElseThrow(() -> new EntityNotFoundException("Stock order not found"));
        assertTransition(order.status(), newStatus);
        order.setStatus(newStatus);
        if (newStatus == StockOrderStatus.CANCELLED) {
            carRepository.findById(order.carId())
                    .ifPresent(car -> carRepository.save(car.withAvailable(true)));
        }
        stockOrderRepository.save(order);
        return AppMapper.toDto(order);
    }

    public StockOrderDto findStockById(UUID id) {
        StockCarOrder order = stockOrderRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Stock order not found"));
        return AppMapper.toDto(order);
    }

    public List<StockOrderDto> findAllStock() {
        return stockOrderRepository.findAll().stream().map(AppMapper::toDto).toList();
    }

    public CustomOrderDto createCustomOrder(UUID customerId, UUID carModelId, Map<ConfigType, UUID> selectedOptionIds) {
        
        User customer = getValidatedClient(customerId);
        User assignedManager = assignManager();

        ConfiguratorService.BuiltConfiguration builtConfiguration =
                configuratorService.buildDomainConfiguration(carModelId, selectedOptionIds);

        CustomCarOrder order = new CustomCarOrder(
                UUID.randomUUID(),
                customer.id(),
                assignedManager.id(),
                LocalDateTime.now(),
                carModelId,
                builtConfiguration.configuration(),
                builtConfiguration.totalPrice(),
                CustomOrderStatus.CREATED);
        customOrderRepository.save(order);
        return AppMapper.toDto(order);
    }

    public CustomOrderDto changeCustomStatus(UUID orderId, CustomOrderStatus newStatus) {
        CustomCarOrder order = customOrderRepository.findById(orderId)
                .orElseThrow(() -> new EntityNotFoundException("Custom order not found"));
        assertTransition(order.status(), newStatus);
        order.setStatus(newStatus);
        customOrderRepository.save(order);
        return AppMapper.toDto(order);
    }

    public CustomOrderDto findCustomById(UUID id) {
        CustomCarOrder order = customOrderRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Custom order not found"));
        return AppMapper.toDto(order);
    }

    public List<CustomOrderDto> findAllCustom() {
        return customOrderRepository.findAll().stream().map(AppMapper::toDto).toList();
    }

    private User getValidatedClient(UUID customerId) {
        User customer = userRepository.findById(customerId)
                .orElseThrow(() -> new EntityNotFoundException("Customer not found"));
        if (customer.role() != Role.CLIENT) {
            throw new DomainValidationException("Only client can create order");
        }
        return customer;
    }

    private User assignManager() {
        List<User> managers = userRepository.findByRole(Role.MANAGER);
        return managerAssignmentPolicy.assignManager(managers);
    }

    private void assertTransition(StockOrderStatus from, StockOrderStatus to) {
        if (!orderTransitionPolicy.canTransition(from, to)) {
            throw new DomainValidationException("Invalid stock status change");
        }
    }

    private void assertTransition(CustomOrderStatus from, CustomOrderStatus to) {
        if (!orderTransitionPolicy.canTransition(from, to)) {
            throw new DomainValidationException("Invalid custom status change");
        }
    }
}

