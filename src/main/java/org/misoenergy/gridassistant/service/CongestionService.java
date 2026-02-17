package org.misoenergy.gridassistant.service;

import org.misoenergy.gridassistant.domain.model.CongestionAlert;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
public class CongestionService {

    private static final Logger log = LoggerFactory.getLogger(CongestionService.class);
    private final long simulatedLatencyMs;
    private final Timer timer;

    public CongestionService(
            @Value("${grid-assistant.services.simulated-latency-ms:150}") long simulatedLatencyMs,
            MeterRegistry registry) {
        this.simulatedLatencyMs = simulatedLatencyMs;
        this.timer = Timer.builder("grid.tool.congestion").register(registry);
    }

    public List<CongestionAlert> getCongestionAlerts() {
        return timer.record(() -> {
            log.info("[cid={}] Fetching congestion alerts", MDC.get("correlationId"));
            sleep();
            Instant now = Instant.now();
            return List.of(
                    new CongestionAlert("CNG-001", "Central-South Interface", "Zone 1, Zone 4",
                            "HIGH", 45.20, 4850.0, 5000.0,
                            "Redispatch generation south of constraint; monitor TLR Level 3", now),
                    new CongestionAlert("CNG-002", "North-Central 345kV Corridor", "Zone 2, Zone 3",
                            "MEDIUM", 12.80, 2900.0, 3200.0,
                            "Monitor closely; curtailment may be needed if wind increases", now),
                    new CongestionAlert("CNG-003", "Metro Load Pocket Import Limit", "Zone 6",
                            "CRITICAL", 78.50, 1480.0, 1500.0,
                            "Activate local generation reserves; coordinate switching with TO", now)
            );
        });
    }

    private void sleep() {
        try { Thread.sleep(simulatedLatencyMs + (long)(Math.random() * 50)); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
