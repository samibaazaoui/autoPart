package org.example.backend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record VenteRequest(
        @NotNull UUID pieceId,
        @NotNull @DecimalMin("0.001") @Digits(integer = 7, fraction = 3) BigDecimal prix
) {}