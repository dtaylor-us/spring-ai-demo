package org.misoenergy.gridassistant.domain.model;

import java.time.Instant;

public record Outage(
        String outageId,
        String facilityName,
        String facilityType,
        String region,
        double capacityMw,
        String status,
        String cause,
        Instant startTime,
        Instant estimatedEndTime
) {}
