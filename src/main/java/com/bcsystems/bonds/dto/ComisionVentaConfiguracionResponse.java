package com.bcsystems.bonds.dto;
import java.math.BigDecimal; import java.util.List;
public record ComisionVentaConfiguracionResponse(BigDecimal porcentaje,List<ComisionVentaRolResponse> roles) {}

