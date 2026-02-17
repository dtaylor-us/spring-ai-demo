package org.misoenergy.gridassistant.domain.model;

import java.time.Instant;

public record CongestionAlert(
        String alertId,
        String constraintName,
        String affectedZones,
        String severity,
        double shadowPrice,
        double flowMw,
        double limitMw,
        String recommendedAction,
        Instant timestamp
) {}
