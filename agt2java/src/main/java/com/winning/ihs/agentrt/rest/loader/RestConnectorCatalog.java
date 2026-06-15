package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestConnectorProfile;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 加载 dgspace/system/rest/connectors.json — UI 连接器描述 */
@Service
public class RestConnectorCatalog {

    private static final Logger log = LoggerFactory.getLogger(RestConnectorCatalog.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public static volatile RestConnectorCatalog INSTANCE;

    private final Map<String, RestConnectorProfile> byId = new LinkedHashMap<>();

    public RestConnectorCatalog() {
        INSTANCE = this;
    }

    @PostConstruct
    public void init() {
        reload();
    }

    public synchronized void reload() {
        byId.clear();
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!RestResourcePaths.isCatalogPresent(props)) {
            return;
        }
        Path file = RestResourcePaths.restRoot(props).resolve("connectors.json");
        if (!Files.isRegularFile(file)) {
            log.info("REST connectors.json not found: {}", file);
            return;
        }
        try {
            JsonNode root = JSON.readTree(file.toFile());
            JsonNode connectors = root != null ? root.get("connectors") : null;
            if (connectors == null || !connectors.isArray()) {
                log.warn("REST connectors.json missing connectors array: {}", file);
                return;
            }
            for (JsonNode node : connectors) {
                RestConnectorProfile profile = parseProfile(node);
                if (profile != null) {
                    byId.put(profile.id(), profile);
                }
            }
            log.info("Loaded {} REST connector profile(s) from {}", byId.size(), file);
        } catch (Exception e) {
            log.warn("Failed to load REST connectors.json: {}", e.getMessage());
        }
    }

    public boolean hasConnectors() {
        return !byId.isEmpty();
    }

    public List<RestConnectorProfile> list() {
        return List.copyOf(byId.values());
    }

    public Optional<RestConnectorProfile> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(byId.get(id.trim()));
    }

    private static RestConnectorProfile parseProfile(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        String id = text(node, "id");
        String name = text(node, "name");
        if (id == null || id.isBlank() || name == null || name.isBlank()) {
            return null;
        }
        return new RestConnectorProfile(
                id.trim(),
                name.trim(),
                text(node, "loginUrl"),
                text(node, "username"),
                text(node, "password"),
                intValue(node, "loginTimeoutMs", 15_000),
                text(node, "currentOrgId"),
                text(node, "orgName"),
                text(node, "hospitalSoid"),
                text(node, "hospitalAreaId"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return "";
        }
        return value.asText("").trim();
    }

    private static int intValue(JsonNode node, String field, int fallback) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return fallback;
        }
        if (value.isNumber()) {
            return value.intValue();
        }
        try {
            return Integer.parseInt(value.asText("").trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
