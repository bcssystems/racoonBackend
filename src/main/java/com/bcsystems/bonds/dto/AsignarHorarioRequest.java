package com.bcsystems.bonds.dto;
import java.time.LocalDate;
public record AsignarHorarioRequest(Integer horarioId, LocalDate vigenteDesde, LocalDate vigenteHasta) {}

