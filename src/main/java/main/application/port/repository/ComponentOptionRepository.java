package main.application.port.repository;

import main.domain.configuration.ComponentOption;
import main.domain.configuration.ConfigType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ComponentOptionRepository {
    void save(ComponentOption option);

    Optional<ComponentOption> findById(UUID id);

    List<ComponentOption> findAll();

    List<ComponentOption> findByNodeType(ConfigType nodeType);

    List<ComponentOption> findByNodeTypeAndModelCode(ConfigType nodeType, String modelCode);

    Optional<ComponentOption> findBaseByNodeTypeAndModelCode(ConfigType nodeType, String modelCode);

    void deleteById(UUID id);
}

