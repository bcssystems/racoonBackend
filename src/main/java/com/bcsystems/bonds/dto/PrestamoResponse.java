package com.bcsystems.bonds.dto;

import com.bcsystems.bonds.domain.PrestamoEmpleado;
import com.bcsystems.bonds.domain.en.EstadoPrestamo;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record PrestamoResponse(
        Long id,
        Integer personaId,
        String personaNombre,
        BigDecimal montoPrincipal,
        BigDecimal tasaInteresPorcentaje,
        Integer numeroParcialidades,
        LocalDateTime fechaCreacion,
        LocalDate fechaPrimerPago,
        EstadoPrestamo estado,
        List<PrestamoParcialidadResponse> parcialidades
) {
    public static PrestamoResponse of(PrestamoEmpleado p) {
        return new PrestamoResponse(
                p.getIdPrestamo(),
                p.getPersona().getIdPersona(),
                p.getPersona().getNombre() + " " + p.getPersona().getApellido(),
                p.getMontoPrincipal(),
                p.getTasaInteresPorcentaje(),
                p.getNumeroParcialidades(),
                p.getFechaCreacion(),
                p.getFechaPrimerPago(),
                p.getEstado(),
                p.getParcialidades().stream().map(PrestamoParcialidadResponse::of).toList()
        );
    }
}

