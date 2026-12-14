package com.nutritrack.bot;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * YAML 1.1 parsers (SnakeYAML, which Spring Boot uses, among them) read a bare {@code off}, {@code on},
 * {@code yes}, {@code no}, {@code y} or {@code n} as a boolean. A key like that silently becomes {@code false} or
 * {@code true} (the {@code off:} block of application.yml was not read for that reason). Every YAML file that code
 * reads is checked here.
 */
class YamlKeysTest {

    /** The module directory when Maven runs the tests; the repository root is its parent. */
    private static final Path MODULE = Path.of("").toAbsolutePath();

    @Test
    void noKeyOfAYamlFileReadByCodeIsABoolean() throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path dir : List.of(MODULE.resolve("src/main/resources"), MODULE.resolve("src/test/resources"),
                MODULE.resolve("../docs/api"))) {
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.filter(file -> file.toString().endsWith(".yml") || file.toString().endsWith(".yaml"))
                        .forEach(files::add);
            }
        }
        assertThat(files).extracting(file -> file.getFileName().toString())
                .contains("application.yml", "app-food-api.yaml");

        List<String> booleanKeys = new ArrayList<>();
        for (Path file : files) {
            try (Reader reader = Files.newBufferedReader(file)) {
                for (Object document : yaml().loadAll(reader)) {
                    collectBooleanKeys(document, MODULE.relativize(file.normalize()) + ":", booleanKeys);
                }
            }
        }
        assertThat(booleanKeys).as("keys read as booleans (quote them)").isEmpty();
    }

    @Test
    void theOpenFoodFactsExampleOfTheBarcodeEndpointIsNamedOff() throws IOException {
        Map<?, ?> api;
        try (Reader reader = Files.newBufferedReader(MODULE.resolve("../docs/api/app-food-api.yaml"))) {
            api = (Map<?, ?>) yaml().load(reader);
        }
        Map<?, ?> examples = at(api, "paths", "/api/app/v1/barcodes/{gtin}", "get", "responses", "200", "content",
                "application/json", "examples");
        List<Object> names = new ArrayList<>(examples.keySet());
        assertThat(names).contains("off", "fdc_branded").allMatch(String.class::isInstance);
        assertThat(at(examples, "off", "value").get("source")).isEqualTo("off_dump");
    }

    private static Yaml yaml() {
        LoaderOptions options = new LoaderOptions();
        options.setCodePointLimit(16 * 1024 * 1024);
        return new Yaml(options);
    }

    private static Map<?, ?> at(Map<?, ?> map, String... keys) {
        Map<?, ?> current = map;
        for (String key : keys) {
            current = (Map<?, ?>) current.get(key);
            assertThat(current).as(key).isNotNull();
        }
        return current;
    }

    private static void collectBooleanKeys(Object node, String path, List<String> found) {
        if (node instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String child = path + "/" + entry.getKey();
                if (entry.getKey() instanceof Boolean) {
                    found.add(child);
                }
                collectBooleanKeys(entry.getValue(), child, found);
            }
        } else if (node instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                collectBooleanKeys(list.get(i), path + "[" + i + "]", found);
            }
        }
    }
}
