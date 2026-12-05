package com.knot.backend.search.infrastructure.llm;

import com.knot.backend.search.domain.SearchToolException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

final class OpenAiSearchTools {

    static final String OUTPUT_ITEMS = "openai_output_items";
    private final ObjectMapper mapper;

    OpenAiSearchTools(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    Map<String, Object> request(
            String model,
            List<Map<String, Object>> messages,
            List<Map<String, Object>> tools
    ) {
        List<Object> input = new ArrayList<>();
        for (Map<String, Object> message : messages) {
            appendInput(
                    input,
                    message
            );
        }
        return Map.of(
                "model",
                model,
                "store",
                false,
                "reasoning",
                Map.of(
                        "effort",
                        "low"
                ),
                "include",
                List.of("reasoning.encrypted_content"),
                "input",
                input,
                "tools",
                tools.stream()
                        .map(this::tool)
                        .toList()
        );
    }

    private void appendInput(
            List<Object> input,
            Map<String, Object> message
    ) {
        if (message.get(OUTPUT_ITEMS) instanceof List<?> outputs) {
            input.addAll(outputs);
            return;
        }
        if ("tool".equals(message.get("role"))) {
            if (!(message.get("tool_call_id") instanceof String id)
                    || !(message.get("content") instanceof String output)) {
                throw invalidResponse();
            }
            input.add(
                    Map.of(
                            "type",
                            "function_call_output",
                            "call_id",
                            id,
                            "output",
                            output
                    )
            );
            return;
        }
        if (!(message.get("role") instanceof String role) || !(message.get("content") instanceof String content)) {
            throw invalidResponse();
        }
        input.add(
                Map.of(
                        "role",
                        role,
                        "content",
                        content
                )
        );
    }

    private Map<String, Object> tool(Map<String, Object> old) {
        if (!"function".equals(old.get("type")) || !(old.get("function") instanceof Map<?, ?> function)
                || !(function.get("name") instanceof String name)
                || !(function.get("parameters") instanceof Map<?, ?> parameters)) {
            throw invalidResponse();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put(
                "type",
                "function"
        );
        result.put(
                "name",
                name
        );
        if (function.get("description") instanceof String description) {
            result.put(
                    "description",
                    description
            );
        }
        result.put(
                "parameters",
                parameters
        );
        result.put(
                "strict",
                false
        );
        return result;
    }

    JsonNode assistantMessage(JsonNode response) {
        JsonNode output = response.path("output");
        if (!"completed".equals(
                response.path("status")
                        .asString()
        ) || !output.isArray()) {
            throw invalidResponse();
        }

        ObjectNode message = mapper.createObjectNode();
        message.put(
                "role",
                "assistant"
        );
        ArrayNode calls = message.putArray("tool_calls");
        ArrayNode retained = message.putArray(OUTPUT_ITEMS);
        for (JsonNode item : output) {
            String type = item.path("type")
                    .asString();
            if ("reasoning".equals(type)) {
                if (item.path("encrypted_content")
                        .isString()) {
                    retained.add(item);
                }
            } else if ("function_call".equals(type)) {
                addCall(
                        calls,
                        item
                );
                retained.add(item);
            } else if ("message".equals(type)) {
                retained.add(item);
                appendText(
                        message,
                        item
                );
            } else {
                throw invalidResponse();
            }
        }
        if (calls.isEmpty() && !message.has("content")) {
            throw invalidResponse();
        }
        return message;
    }

    private void appendText(
            ObjectNode message,
            JsonNode item
    ) {
        for (JsonNode content : item.path("content")) {
            if ("refusal".equals(
                    content.path("type")
                            .asString()
            )) {
                throw invalidResponse();
            }
            if ("output_text".equals(
                    content.path("type")
                            .asString()
            )) {
                message.put(
                        "content",
                        message.path("content")
                                .asString("")
                                + content.path("text")
                                        .asString("")
                );
            }
        }
    }

    private void addCall(
            ArrayNode calls,
            JsonNode item
    ) {
        String id = item.path("call_id")
                .asString("");
        String name = item.path("name")
                .asString("");
        if (id.isBlank() || name.isBlank() || !item.path("arguments")
                .isString()) {
            throw invalidResponse();
        }
        ObjectNode call = calls.addObject();
        call.put(
                "id",
                id
        );
        call.put(
                "type",
                "function"
        );
        ObjectNode function = call.putObject("function");
        function.put(
                "name",
                name
        );
        function.put(
                "arguments",
                item.path("arguments")
                        .asString()
        );
    }

    private SearchToolException invalidResponse() {
        return new SearchToolException("INVALID_MODEL_TOOL_CALL");
    }
}
