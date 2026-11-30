package com.bcsystems.bonds.dto;
import java.util.List;
public record NominaReviewRequest(List<Long> comisionIds,List<Long> deduccionIds){}

