package main.infrastructure.policy;

import main.application.port.policy.CompatibilityPolicy;
import main.domain.configuration.ComponentOption;

public class DefaultCompatibilityPolicy implements CompatibilityPolicy {
    @Override
    public boolean isCompatible(String modelCode, ComponentOption option) {
        return option != null && option.compatibleModelCodes().contains(modelCode);
    }
}

