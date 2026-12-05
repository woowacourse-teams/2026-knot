package com.knot.backend.search.infrastructure.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.knot.backend.search.domain.SearchToolException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class OpenAiSearchToolsTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final OpenAiSearchTools protocol = new OpenAiSearchTools(mapper);

    @Test
    void preservesToolCallIdAndEncryptedReasoningInStatelessFollowup() {
        JsonNode assistant = protocol.assistantMessage(
                mapper.readTree(
                        """
                                {
                                  "status": "completed",
                                  "output": [
                                    {"type": "reasoning", "encrypted_content": "opaque", "summary": []},
                                    {"type":"message","role":"assistant","phase":"commentary","content":[{"type":"output_text","text":"Checking"}]},
                                    {"type": "function_call", "call_id": "call_1", "name": "lookup", "arguments": "{}"}
                                  ]
                                }
                                """
                )
        );
        assertThat(
                assistant.path("tool_calls")
                        .get(0)
                        .path("id")
                        .asString()
        ).isEqualTo("call_1");

        @SuppressWarnings("unchecked")
        Map<String, Object> previous = mapper.convertValue(
                assistant,
                Map.class
        );
        Map<String, Object> toolResult = Map.of(
                "role",
                "tool",
                "tool_call_id",
                "call_1",
                "content",
                "found"
        );
        Map<String, Object> definition = Map.of(
                "type",
                "function",
                "function",
                Map.of(
                        "name",
                        "lookup",
                        "parameters",
                        Map.of(
                                "type",
                                "object"
                        )
                )
        );
        JsonNode request = mapper.valueToTree(
                protocol.request(
                        "gpt-6.2-sol",
                        List.of(
                                previous,
                                toolResult
                        ),
                        List.of(definition)
                )
        );

        assertThat(
                request.path("store")
                        .asBoolean()
        ).isFalse();
        assertThat(
                request.path("tools")
                        .get(0)
                        .path("name")
                        .asString()
        ).isEqualTo("lookup");
        assertThat(
                request.at("/input/1/phase")
                        .asString()
        ).isEqualTo("commentary");
        assertThat(
                request.at("/input/1/content/0/text")
                        .asString()
        ).isEqualTo("Checking");
        assertThat(
                request.path("input")
                        .get(0)
                        .path("type")
                        .asString()
        ).isEqualTo("reasoning");
        assertThat(
                request.path("input")
                        .get(2)
                        .path("call_id")
                        .asString()
        ).isEqualTo("call_1");
        assertThat(
                request.path("input")
                        .get(3)
                        .path("type")
                        .asString()
        ).isEqualTo("function_call_output");
        assertThat(
                request.path("input")
                        .get(3)
                        .path("call_id")
                        .asString()
        ).isEqualTo("call_1");
    }

    @Test
    void rejectsIncompleteResponseInsteadOfTreatingItAsNoMoreTools() {
        assertThatThrownBy(() -> protocol.assistantMessage(mapper.readTree("""
                {"status":"incomplete","output":[]}
                """))).isInstanceOf(SearchToolException.class);
    }
}
