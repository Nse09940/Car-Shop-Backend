package main.application.dto;

import main.domain.Money;

import java.util.Set;
import java.util.UUID;

public record PartDto(
        UUID id,
        String name,
        String partNumber,
        Money price,
        Set<String> compatibleModelCodes) {
}

