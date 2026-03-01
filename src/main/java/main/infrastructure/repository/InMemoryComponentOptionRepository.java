package main.infrastructure.repository;

import main.application.port.repository.ComponentOptionRepository;
import main.domain.configuration.ComponentOption;
import main.domain.configuration.ConfigType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class InMemoryComponentOptionRepository implements ComponentOptionRepository {
    private final Map<UUID, ComponentOption> storage = new HashMap<>();

    @Override
    public void save(ComponentOption option) {
        storage.put(option.id(), option);
    }

    @Override
    public Optional<ComponentOption> findById(UUID id) {
        return Optional.ofNullable(storage.get(id));
    }

    @Override
    public List<ComponentOption> findAll() {
        return new ArrayList<>(storage.values());
    }

    @Override
    public List<ComponentOption> findByNodeType(ConfigType nodeType) {
        return storage.values()
                .stream()
                .filter(option -> option.nodeType() == nodeType)
                .toList();
    }

    @Override
    public List<ComponentOption> findByNodeTypeAndModelCode(ConfigType nodeType, String modelCode) {
        return storage.values()
                .stream()
                .filter(option -> option.nodeType() == nodeType)
                .filter(option -> option.isCompatibleWith(modelCode))
                .toList();
    }

    @Override
    public Optional<ComponentOption> findBaseByNodeTypeAndModelCode(ConfigType nodeType, String modelCode) {
        return storage.values()
                .stream()
                .filter(option -> option.nodeType() == nodeType)
                .filter(ComponentOption::baseOption)
                .filter(option -> option.isCompatibleWith(modelCode))
                .findFirst();
    }

    @Override
    public void deleteById(UUID id) {
        storage.remove(id);
    }
}

