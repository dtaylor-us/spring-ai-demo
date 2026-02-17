package org.misoenergy.gridassistant.domain.model;

import java.time.Instant;
import java.util.List;

public record LoadForecast(
        String region,
        double currentLoadMw,
        double forecastedPeakMw,
        Instant peakTime,
        List<HourlyForecast> hourlyForecasts,
        Instant generatedAt
) {
    public record HourlyForecast(int hourAhead, double forecastMw) {}
}
