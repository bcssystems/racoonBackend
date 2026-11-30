package com.bcsystems.bonds.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PrestamoUpdateRequest(
        BigDecimal montoPrincipal,
        BigDecimal tasaInteresPorcentaje,
        Integer numeroParcialidades,
        LocalDate fechaPrimerPago
) {}

