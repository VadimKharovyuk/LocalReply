package dev.mailreply.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.mailreply.config.AppProperties;
import dev.mailreply.exception.LlmException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tiny Ollama {@code /api/chat} client.
 *
 * <p>Deliberately not using Spring AI: one endpoint and a JSON schema is all this
 * project needs, and keeping the HTTP call explicit makes the code easier to audit.</p>
 */
@Component
public class OllamaClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaClient.class);
    private static final double TEMPERATURE = 0.3;

    private final RestClient rest;
    private final AppProperties.Ollama cfg;
    private final ObjectMapper mapper;

    public OllamaClient(AppProperties props, ObjectMapper mapper) {
        this.cfg = props.ollama();
        this.mapper = mapper;

        Duration timeout = cfg.timeout() == null ? Duration.ofMinutes(5) : cfg.timeout();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(timeout);

        this.rest = RestClient.builder()
                .baseUrl(cfg.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * Sends one system + user message and deserializes Ollama's structured JSON answer.
     *
     * @param schema JSON schema passed as {@code format}; Ollama constrains the output to it
     */
    public <T> T chatJson(String system, String user, Map<String, Object> schema, Class<T> type) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.model());
        body.put("stream", false);
        body.put("format", schema);
        body.put("options", Map.of("temperature", TEMPERATURE, "num_ctx", Math.max(512, cfg.numCtx())));
        if (cfg.think() != null) {
            body.put("think", cfg.think());
        }
        body.put("messages", List.of(
                Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", user)));

        try {
            JsonNode response = rest.post()
                    .uri("/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null) {
                throw new LlmException("Ollama returned an empty response");
            }
            if (!response.path("error").asText("").isBlank()) {
                throw new LlmException("Ollama error: " + response.path("error").asText());
            }
            String content = response.path("message").path("content").asText("");
            if (content.isBlank()) {
                throw new LlmException("Ollama returned no message content");
            }
            return mapper.readValue(stripCodeFence(content), type);
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            log.debug("Ollama request failed", e);
            throw new LlmException("Ollama call failed: " + e.getMessage(), e);
        }
    }

    /**
     * Small local models sometimes wrap JSON in a markdown fence despite the schema.
     */
    private static String stripCodeFence(String raw) {
        String text = raw.strip();
        if (!text.startsWith("```")) {
            return text;
        }
        int firstNewline = text.indexOf('\n');
        if (firstNewline < 0) {
            return text;
        }
        text = text.substring(firstNewline + 1);
        if (text.endsWith("```")) {
            text = text.substring(0, text.length() - 3);
        }
        return text.strip();
    }
}
