package com.nutritrack.bot.stats;

import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * {@code /actuator/foodlog}: aggregate logging metrics for the operator (no per-user data). The actuator port
 * is published on localhost only (docker-compose.yml); exposure is set by {@code MANAGEMENT_ENDPOINTS}.
 */
@Component
@Endpoint(id = "foodlog")
public class FoodLogEndpoint {

    private final FoodLogMetrics metrics;

    public FoodLogEndpoint(FoodLogMetrics metrics) {
        this.metrics = metrics;
    }

    @ReadOperation
    public Map<String, Object> metrics() {
        return metrics.snapshot().asMap();
    }
}
