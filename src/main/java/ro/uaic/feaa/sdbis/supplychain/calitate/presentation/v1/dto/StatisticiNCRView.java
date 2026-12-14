package ro.uaic.feaa.sdbis.supplychain.calitate.presentation.v1.dto;

import java.io.Serializable;

/**
 * Aggregated metrics view for Non-Conformance Reports (FIX REST-FAZA-3).
 */
public record StatisticiNCRView(
        long totalNCR,
        long ncrDeschise,
        long ncrInAnaliza,
        long ncrInchise,
        long ncrEscaladate,
        double procentSolutionare
) implements Serializable {}
