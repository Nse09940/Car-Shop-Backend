package main.application.service;

import main.application.dto.CarConfigurationDto;
import main.application.dto.ConfigurationPriceDto;
import main.application.mapper.AppMapper;
import main.application.port.policy.CompatibilityPolicy;
import main.application.port.repository.CarModelRepository;
import main.application.port.repository.ComponentOptionRepository;
import main.domain.exception.DomainValidationException;
import main.domain.exception.EntityNotFoundException;
import main.domain.exception.IncompatibleComponentException;
import main.domain.car.CarModel;
import main.domain.Money;
import main.domain.configuration.CarConfiguration;
import main.domain.configuration.ComponentOption;
import main.domain.configuration.ConfigType;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class ConfiguratorService {
    private final CarModelRepository carModelRepository;
    private final ComponentOptionRepository componentOptionRepository;
    private final CompatibilityPolicy compatibilityPolicy;

    public ConfiguratorService(
            CarModelRepository carModelRepository,
            ComponentOptionRepository componentOptionRepository,
            CompatibilityPolicy compatibilityPolicy) {
        this.carModelRepository = Objects.requireNonNull(carModelRepository, "carModelRepository is required");
        this.componentOptionRepository = Objects.requireNonNull(componentOptionRepository, "componentOptionRepository is required");
        this.compatibilityPolicy = Objects.requireNonNull(compatibilityPolicy, "compatibilityPolicy is required");
    }

    public CarConfigurationDto getBaseConfiguration(UUID modelId) {
        CarModel carModel = getModelOrThrow(modelId);
        Map<ConfigType, String> selected = new EnumMap<>(ConfigType.class);
        for (ConfigType requiredNode : carModel.requiredTypes()) {
            ComponentOption baseOption = componentOptionRepository
                    .findBaseByNodeTypeAndModelCode(requiredNode, carModel.modelCode())
                    .orElseThrow(() -> new DomainValidationException("Base option is missing"));
            selected.put(requiredNode, baseOption.name());
        }
        return new CarConfigurationDto(carModel.id(), selected);
    }

    public Map<ConfigType, List<ComponentOption>> getAvailableOptions(UUID modelId) {
        CarModel carModel = getModelOrThrow(modelId);
        Map<ConfigType, List<ComponentOption>> result = new EnumMap<>(ConfigType.class);
        for (ConfigType requiredNode : carModel.requiredTypes()) {
            List<ComponentOption> options = componentOptionRepository.findByNodeTypeAndModelCode(requiredNode, carModel.modelCode());
            result.put(requiredNode, options);
        }
        return result;
    }

    public ConfigurationPriceDto buildConfiguration(UUID modelId, Map<ConfigType, UUID> selectedOptionIds) {
        BuiltConfiguration built = buildDomainConfiguration(modelId, selectedOptionIds);
        return AppMapper.toDto(built, modelId);
    }

    public BuiltConfiguration buildDomainConfiguration(UUID modelId, Map<ConfigType, UUID> selectedOptionIds) {
        CarModel carModel = getModelOrThrow(modelId);
        if (selectedOptionIds == null) {
            throw new DomainValidationException("Selected options are required");
        }
        Map<ConfigType, ComponentOption> selected = new EnumMap<>(ConfigType.class);
        for (ConfigType requiredNode : carModel.requiredTypes()) {
            UUID optionId = selectedOptionIds.get(requiredNode);
            if (optionId == null) {
                throw new DomainValidationException("Required option is missing");
            }
            ComponentOption option = componentOptionRepository.findById(optionId)
                    .orElseThrow(() -> new EntityNotFoundException("Option not found"));
            if (!compatibilityPolicy.isCompatible(carModel.modelCode(), option)) {
                throw new IncompatibleComponentException("Option is not compatible");
            }
            selected.put(requiredNode, option);
        }
        CarConfiguration configuration = new CarConfiguration(selected);
        configuration.validateRequiredNodes(carModel.requiredTypes());
        Money totalPrice = carModel.basePrice().add(configuration.totalSurcharge());
        return new BuiltConfiguration(configuration, totalPrice);
    }

    private CarModel getModelOrThrow(UUID modelId) {
        return carModelRepository.findById(modelId)
                .orElseThrow(() -> new EntityNotFoundException("Car model not found"));
    }

    public record BuiltConfiguration(
            CarConfiguration configuration,
            Money totalPrice) {
    }
}

