package main.application.port.policy;

import main.domain.configuration.ComponentOption;

public interface CompatibilityPolicy {
    boolean isCompatible(String modelCode, ComponentOption option);
}

