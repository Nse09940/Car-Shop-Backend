package main.domain.configuration;

import main.domain.exception.DomainValidationException;
import main.domain.Money;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class CarConfiguration {
    private final Map<ConfigType, ComponentOption> selectedOptions;

    public CarConfiguration(Map<ConfigType, ComponentOption> selectedOptions) {
        Objects.requireNonNull(selectedOptions, "selectedOptions is required");
        this.selectedOptions = Map.copyOf(selectedOptions);
    }

    public Map<ConfigType, ComponentOption> selectedOptions() {
        return selectedOptions;
    }

    public void validateRequiredNodes(Set<ConfigType> requiredNodes) {
        for (ConfigType requiredNode : requiredNodes) {
            if (!selectedOptions.containsKey(requiredNode)) {
                throw new DomainValidationException("Required option is missing");
            }
        }
    }

    public Money totalSurcharge() {
        return selectedOptions.values()
                .stream()
                .map(ComponentOption::surcharge)
                .reduce(new Money(0), Money::add);
    }
}

