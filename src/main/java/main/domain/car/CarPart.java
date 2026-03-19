package main.domain.car;

import main.domain.Money;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record CarPart(
        UUID id,
        String name,
        String partNumber,
        Money price,
        Set<String> compatibleModelCodes) {

    public CarPart {
        Objects.requireNonNull(id, "id is required");
        Objects.requireNonNull(name, "name is required");
        Objects.requireNonNull(partNumber, "partNumber is required");
        Objects.requireNonNull(price, "price is required");
        compatibleModelCodes = Set.copyOf(Objects.requireNonNull(compatibleModelCodes, "compatibleModelCodes is required"));
    }
}

