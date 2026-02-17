package org.misoenergy.gridassistant.service;

import org.misoenergy.gridassistant.domain.model.LmpPrice;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

@Service
public class LmpPricingService {

    private static final Logger log = LoggerFactory.getLogger(LmpPricingService.class);
    private final long simulatedLatencyMs;
    private final Timer timer;

    private static final Map<String, double[]> ZONE_PRICES = new LinkedHashMap<>();
    static {
        ZONE_PRICES.put("Zone 1", new double[]{28.45, 3.20, 0.85});
        ZONE_PRICES.put("Zone 2", new double[]{31.10, 5.75, 1.10});
        ZONE_PRICES.put("Zone 3", new double[]{26.80, 1.50, 0.65});
        ZONE_PRICES.put("Zone 4", new double[]{33.90, 8.40, 1.35});
        ZONE_PRICES.put("Zone 5", new double[]{29.60, 2.80, 0.90});
        ZONE_PRICES.put("Zone 6", new double[]{35.20, 10.15, 1.50});
        ZONE_PRICES.put("Zone 7", new double[]{27.15, 2.10, 0.70});
        ZONE_PRICES.put("Zone 8", new double[]{30.50, 4.60, 1.05});
    }

    public LmpPricingService(
            @Value("${grid-assistant.services.simulated-latency-ms:150}") long simulatedLatencyMs,
            MeterRegistry registry) {
        this.simulatedLatencyMs = simulatedLatencyMs;
        this.timer = Timer.builder("grid.tool.lmp_pricing").register(registry);
    }

    public List<LmpPrice> getCurrentPrices(String region) {
        return timer.record(() -> {
            log.info("[cid={}] LMP prices request region='{}'", MDC.get("correlationId"), region);
            sleep();
            if (region == null || region.isBlank() || region.equalsIgnoreCase("all")) {
                return ZONE_PRICES.entrySet().stream().map(e -> build(e.getKey(), e.getValue())).toList();
            }
            return ZONE_PRICES.entrySet().stream()
                    .filter(e -> e.getKey().equalsIgnoreCase(region)
                            || e.getKey().toLowerCase().contains(region.toLowerCase()))
                    .map(e -> build(e.getKey(), e.getValue())).toList();
        });
    }

    private LmpPrice build(String zone, double[] c) {
        double j = (Math.random() - 0.5) * 2.0;
        return new LmpPrice(zone, r(c[0] + j), r(c[1] + j * 0.3), r(c[2]), "$/MWh", Instant.now());
    }

    private double r(double v) { return Math.round(v * 100.0) / 100.0; }

    private void sleep() {
        try { Thread.sleep(simulatedLatencyMs + (long)(Math.random() * 50)); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
