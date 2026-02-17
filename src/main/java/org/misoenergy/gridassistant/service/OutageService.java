package org.misoenergy.gridassistant.service;

import org.misoenergy.gridassistant.domain.model.Outage;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class OutageService {

    private static final Logger log = LoggerFactory.getLogger(OutageService.class);
    private final long simulatedLatencyMs;
    private final Timer timer;

    public OutageService(
            @Value("${grid-assistant.services.simulated-latency-ms:150}") long simulatedLatencyMs,
            MeterRegistry registry) {
        this.simulatedLatencyMs = simulatedLatencyMs;
        this.timer = Timer.builder("grid.tool.outage").register(registry);
    }

    public List<Outage> getOutages() {
        return timer.record(() -> {
            log.info("[cid={}] Fetching outages", MDC.get("correlationId"));
            sleep();
            Instant now = Instant.now();
            return List.of(
                    new Outage("OUT-001", "Prairie Wind Farm Unit 3", "Generator", "Central",
                            200.0, "Forced", "Bearing failure in main turbine",
                            now.minus(4, ChronoUnit.HOURS), now.plus(18, ChronoUnit.HOURS)),
                    new Outage("OUT-002", "Lakeside-Riverside 345kV Line", "Transmission", "North",
                            0.0, "Planned", "Scheduled maintenance - insulator replacement",
                            now.minus(1, ChronoUnit.HOURS), now.plus(8, ChronoUnit.HOURS)),
                    new Outage("OUT-003", "Delta Gas Turbine Unit 1", "Generator", "South",
                            350.0, "Forced", "Combustion chamber inspection required",
                            now.minus(2, ChronoUnit.HOURS), now.plus(12, ChronoUnit.HOURS)),
                    new Outage("OUT-004", "Metro Substation Transformer T2", "Transformer", "East",
                            500.0, "Emergency", "Oil leak detected - safety shutdown",
                            now.minus(30, ChronoUnit.MINUTES), now.plus(24, ChronoUnit.HOURS))
            );
        });
    }

    private void sleep() {
        try { Thread.sleep(simulatedLatencyMs + (long)(Math.random() * 50)); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
