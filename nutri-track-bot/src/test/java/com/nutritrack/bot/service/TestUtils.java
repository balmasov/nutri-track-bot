package com.nutritrack.bot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.*;

public class TestUtils {

    public static InputStream replacePlaceholderInJsonFile(String classpathResource, String replacement) throws IOException {
        ObjectMapper objectMapper = new ObjectMapper();
        // Load the JSON fixture from the test classpath
        JsonNode rootNode;
        try (InputStream in = TestUtils.class.getClassLoader().getResourceAsStream(classpathResource)) {
            if (in == null) {
                throw new FileNotFoundException("Test fixture not found on classpath: " + classpathResource);
            }
            rootNode = objectMapper.readTree(in);
        }

        // Modify the 'body' element
        String bodyContent = rootNode.get("body").asText();
        bodyContent = bodyContent.replace("%s", replacement);
        ((ObjectNode) rootNode).put("body", bodyContent);

        // Convert the modified JSON to an InputStream
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(baos, rootNode);
        byte[] jsonBytes = baos.toByteArray();

        return new ByteArrayInputStream(jsonBytes);
    }

}
