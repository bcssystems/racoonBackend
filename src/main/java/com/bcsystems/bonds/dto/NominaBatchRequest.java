package com.bcsystems.bonds.dto;
import java.time.LocalDate;
public record NominaBatchRequest(LocalDate fechaInicio,LocalDate fechaFin,LocalDate fechaPago){}

