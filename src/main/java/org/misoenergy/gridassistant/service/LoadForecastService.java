package org.misoenergy.gridassistant.service;

import org.misoenergy.gridassistant.domain.model.LoadForecast;
import org.misoenergy.gridassistant.domain.model.LoadForecast.HourlyForecast;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.IntStream;

@Service
public class LoadForecastService {

    private static final Logger log = LoggerFactory.getLogger(LoadForecastService.class);
    private final long simulatedLatencyMs;
    private final Timer timer;

    private static final Map<String, double[]> REGION_LOADS = Map.of(
            "Central", new double[]{85000, 92000},
            "South", new double[]{72000, 78500},
            "North", new double[]{45000, 51000},
            "East", new double[]{63000, 68200},
            "West", new double[]{38000, 42500}
    );

    public LoadForecastService(
            @Value("${grid-assistant.services.simulated-latency-ms:150}") long simulatedLatencyMs,
            MeterRegistry registry) {
        this.simulatedLatencyMs = simulatedLatencyMs;
        this.timer = Timer.builder("grid.tool.load_forecast").register(registry);
    }

    public List<LoadForecast> getForecasts(String region) {
        return timer.record(() -> {
            log.info("[cid={}] Load forecast request region='{}'", MDC.get("correlationId"), region);
            sleep();
            if (region == null || region.isBlank() || region.equalsIgnoreCase("all")) {
                return REGION_LOADS.entrySet().stream().map(e -> build(e.getKey(), e.getValue())).toList();
            }
            return REGION_LOADS.entrySet().stream()
                    .filter(e -> e.getKey().equalsIgnoreCase(region)
                            || e.getKey().toLowerCase().contains(region.toLowerCase()))
                    .map(e -> build(e.getKey(), e.getValue())).toList();
        });
    }

    private LoadForecast build(String region, double[] l) {
        double j = (Math.random() - 0.5) * 1000;
        double cur = l[0] + j, peak = l[1] + j * 1.2;
        Instant now = Instant.now();
        List<HourlyForecast> hourly = IntStream.rangeClosed(1, 24)
                .mapToObj(h -> new HourlyForecast(h,
                        Math.round((cur + (peak - cur) * Math.sin(Math.PI * h / 24.0)) * 10.0) / 10.0))
                .toList();
        return new LoadForecast(region, Math.round(cur * 10.0) / 10.0, Math.round(peak * 10.0) / 10.0,
                now.plus(6, ChronoUnit.HOURS), hourly, now);
    }

    private void sleep() {
        try { Thread.sleep(simulatedLatencyMs + (long)(Math.random() * 50)); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
