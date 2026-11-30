package com.bcsystems.bonds.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.math.BigDecimal;

public record PersonaResponse(
    Integer idPersona,
    String nombre,
    String apellido,
    String telefono,
    String usuario,
    RolResponse rol,
    Boolean activa,
    LocalDateTime fechaRegistro,
    List<Integer> permisosAdicionales,
    BigDecimal sueldoSemanal,
    BigDecimal sueldoHora
) {}
