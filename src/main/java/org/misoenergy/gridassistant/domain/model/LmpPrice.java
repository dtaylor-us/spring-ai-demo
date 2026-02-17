package org.misoenergy.gridassistant.domain.model;

import java.time.Instant;

public record LmpPrice(
        String zone,
        double energyComponent,
        double congestionComponent,
        double lossComponent,
        String unit,
        Instant timestamp
) {
    public double totalLmp() {
        return Math.round((energyComponent + congestionComponent + lossComponent) * 100.0) / 100.0;
    }
}
