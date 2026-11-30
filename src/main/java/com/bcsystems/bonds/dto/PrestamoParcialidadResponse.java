package com.bcsystems.bonds.dto;

import com.bcsystems.bonds.domain.PrestamoParcialidad;
import com.bcsystems.bonds.domain.en.EstadoParcialidad;
import java.math.BigDecimal;
import java.time.LocalDate;

public record PrestamoParcialidadResponse(
        Long id,
        Integer numero,
        BigDecimal capital,
        BigDecimal interes,
        BigDecimal monto,
        BigDecimal saldo,
        LocalDate fechaVencimiento,
        EstadoParcialidad estado
) {
    public static PrestamoParcialidadResponse of(PrestamoParcialidad p) {
        return new PrestamoParcialidadResponse(p.getIdParcialidad(), p.getNumero(), p.getCapital(), p.getInteres(),
                p.getMonto(), p.getSaldo(), p.getFechaVencimiento(), p.getEstado());
    }
}

