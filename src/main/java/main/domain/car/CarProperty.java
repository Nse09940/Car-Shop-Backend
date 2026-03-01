package main.domain.car;

import main.domain.exception.DomainValidationException;

import java.util.Objects;

public record CarProperty(
        CarType carType,
        FuelType fuelType,
        int horsepower,
        int engineVolume,
        TransmissionType transmissionType,
        DriveType driveType) {

    public CarProperty {
        Objects.requireNonNull(carType, "bodyType is required");
        Objects.requireNonNull(fuelType, "fuelType is required");
        Objects.requireNonNull(transmissionType, "transmissionType is required");
        Objects.requireNonNull(driveType, "driveType is required");
        if (horsepower <= 0) throw new DomainValidationException("Horsepower must be positive");
        if (engineVolume <= 0) throw new DomainValidationException("Engine volume must be positive");
    }
}

