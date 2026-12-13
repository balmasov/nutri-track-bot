package com.nutritrack.bot.food.refresh;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.appapi.packs.PackManifest;
import com.nutritrack.bot.appapi.packs.PackStore;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code /actuator/datarefresh}: the last data refresh (what was loaded, what was published, the error
 * if it failed) and the packs currently published. For the operator only: the actuator port is published
 * on localhost (docker-compose.yml) and is not proxied to the internet; exposure is set by
 * {@code MANAGEMENT_ENDPOINTS}.
 */
@Component
@Endpoint(id = "datarefresh")
public class DataRefreshEndpoint {

    private final DataRefreshRepository repository;
    private final DataRefreshProperties properties;
    private final PackStore packs;
    private final ObjectMapper json = new ObjectMapper();

    public DataRefreshEndpoint(DataRefreshRepository repository, DataRefreshProperties properties, PackStore packs) {
        this.repository = repository;
        this.properties = properties;
        this.packs = packs;
    }

    @ReadOperation
    public Map<String, Object> status() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("scheduled", properties.enabled());
        status.put("cron", properties.cron());
        Map<String, Object> lastRun = repository.lastRun().orElse(null);
        if (lastRun != null && lastRun.get("packs") instanceof String published) {
            try {
                lastRun.put("packs", json.readValue(published, List.class));
            } catch (JsonProcessingException e) {
                // keep the text
            }
        }
        status.put("lastRun", lastRun);
        List<Map<String, Object>> current = packs.manifest().packs().stream().map(DataRefreshEndpoint::pack).toList();
        status.put("packs", current);
        return status;
    }

    private static Map<String, Object> pack(PackManifest.Entry entry) {
        Map<String, Object> pack = new LinkedHashMap<>();
        pack.put("name", entry.name());
        pack.put("version", entry.version());
        pack.put("builtAt", entry.builtAt());
        pack.put("size", entry.size());
        pack.put("rowCounts", entry.rowCounts());
        pack.put("sourceReleases", entry.sourceReleases());
        return pack;
    }
}
