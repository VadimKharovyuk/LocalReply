package dev.mailreply.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.mailreply.config.AppProperties;
import dev.mailreply.dto.OllamaModelDto;
import dev.mailreply.exception.LlmException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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
    /** Upper bound for the automatic retry after an empty answer. */
    private static final int MAX_RETRY_TOKENS = 4096;

    private final RestClient rest;
    private final AppProperties.Ollama cfg;
    private final ObjectMapper mapper;
    private final Map<String, Set<String>> capabilitiesCache = new ConcurrentHashMap<>();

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
     * Lists installed models that can actually chat. Embedding-only models are hidden.
     */
    public List<OllamaModelDto> listModels() {
        try {
            JsonNode response = rest.get()
                    .uri("/api/tags")
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null) {
                throw new LlmException("Ollama returned an empty model list");
            }
            String error = response.path("error").asText("");
            if (!error.isBlank()) {
                throw new LlmException("Ollama error: " + error);
            }

            List<OllamaModelDto> models = new ArrayList<>();
            for (JsonNode model : response.path("models")) {
                String name = model.path("name").asText("");
                if (name.isBlank()) {
                    continue;
                }
                Set<String> capabilities = capabilities(name);
                boolean embeddingOnly = capabilities.contains("embedding")
                        && !capabilities.contains("completion");
                boolean chatCapable = capabilities.contains("completion")
                        || (capabilities.isEmpty() && !looksLikeEmbedding(name));
                if (embeddingOnly || !chatCapable) {
                    continue;
                }
                models.add(new OllamaModelDto(
                        name,
                        model.path("size").asLong(0),
                        model.path("details").path("parameter_size").asText(""),
                        model.path("details").path("family").asText("")));
            }
            models.sort(Comparator.comparing(OllamaModelDto::name, String.CASE_INSENSITIVE_ORDER));
            return models;
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("Failed to list Ollama models: " + e.getMessage(), e);
        }
    }

    /**
     * Sends one system + user message and deserializes Ollama's structured JSON answer.
     *
     * @param model  model selected in the UI; {@code null} means the configured default
     * @param schema JSON schema passed as {@code format}; Ollama constrains the output to it
     */
    public <T> T chatJson(String model, String system, String user,
                          Map<String, Object> schema, Class<T> type) {
        return chatJson(model, system, user, schema, type, 0);
    }

    /**
     * Same as {@link #chatJson(String, String, String, Map, Class)}, but caps the number
     * of generated tokens. A small {@code num_predict} keeps short tasks (triage) from
     * rambling and noticeably reduces time and heat.
     *
     * @param maxTokens positive limit, or {@code 0} for the model default
     */
    public <T> T chatJson(String model, String system, String user,
                          Map<String, Object> schema, Class<T> type, int maxTokens) {
        String effectiveModel = resolveModel(model);
        try {
            JsonNode response = send(effectiveModel, system, user, schema, maxTokens);
            // Empty content with a token cap usually means the model spent the whole budget
            // (often on hidden reasoning) before writing the answer: retry once with more room.
            if (contentOf(response).isBlank() && maxTokens > 0
                    && response != null && response.path("error").asText("").isBlank()) {
                int bigger = Math.min(maxTokens * 4, MAX_RETRY_TOKENS);
                log.info("Model {} returned no content within {} tokens (done_reason={}); retrying with {}",
                        effectiveModel, maxTokens, response.path("done_reason").asText("?"), bigger);
                response = send(effectiveModel, system, user, schema, bigger);
            }

            if (response == null) {
                throw new LlmException("Ollama returned an empty response");
            }
            if (!response.path("error").asText("").isBlank()) {
                throw new LlmException("Ollama error: " + response.path("error").asText());
            }
            String content = contentOf(response);
            if (content.isBlank()) {
                String reason = response.path("done_reason").asText("");
                boolean thinkingOnly = !response.path("message").path("thinking").asText("").isBlank();
                throw new LlmException("Ollama returned no message content from " + effectiveModel
                        + (reason.isBlank() ? "" : " (done_reason=" + reason + ")")
                        + (thinkingOnly ? ": the model only produced reasoning. Pick a non-thinking model"
                        + " or raise the token limit." : ". Check that this model can generate text."));
            }
            return mapper.readValue(stripCodeFence(content), type);
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            log.debug("Ollama request failed for model {}", effectiveModel, e);
            throw new LlmException(
                    "Ollama call failed for " + effectiveModel + ": " + e.getMessage(), e);
        }
    }

    private static String contentOf(JsonNode response) {
        return response == null ? "" : response.path("message").path("content").asText("");
    }

    private JsonNode send(String effectiveModel, String system, String user,
                          Map<String, Object> schema, int maxTokens) {
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("temperature", TEMPERATURE);
        options.put("num_ctx", Math.max(512, cfg.numCtx()));
        if (maxTokens > 0) {
            options.put("num_predict", maxTokens);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", effectiveModel);
        body.put("stream", false);
        body.put("format", schema);
        body.put("options", options);
        if (cfg.think() != null && supportsThinking(effectiveModel)) {
            body.put("think", cfg.think());
        }
        body.put("messages", List.of(
                Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", user)));

        return rest.post()
                .uri("/api/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);
    }

    /**
     * Backwards-compatible overload that always uses {@code app.ollama.model}.
     */
    public <T> T chatJson(String system, String user, Map<String, Object> schema, Class<T> type) {
        return chatJson(null, system, user, schema, type);
    }

    private String resolveModel(String requested) {
        if (requested != null && !requested.isBlank()) {
            return requested.strip();
        }
        if (cfg.model() == null || cfg.model().isBlank()) {
            throw new LlmException("No Ollama model configured");
        }
        return cfg.model().strip();
    }

    private boolean supportsThinking(String model) {
        return capabilities(model).contains("thinking");
    }

    /**
     * Reads {@code /api/show} capabilities so we can hide embedding models and only send
     * the {@code think} option to models that understand it.
     */
    private Set<String> capabilities(String model) {
        Set<String> cached = capabilitiesCache.get(model);
        if (cached != null) {
            return cached;
        }
        try {
            JsonNode response = rest.post()
                    .uri("/api/show")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", model))
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null || !response.path("error").asText("").isBlank()) {
                return Set.of();
            }

            Set<String> capabilities = new LinkedHashSet<>();
            for (JsonNode capability : response.path("capabilities")) {
                String value = capability.asText("");
                if (!value.isBlank()) {
                    capabilities.add(value);
                }
            }
            Set<String> result = Set.copyOf(capabilities);
            capabilitiesCache.put(model, result);
            return result;
        } catch (Exception e) {
            log.debug("Cannot inspect model {}: {}", model, e.getMessage());
            return Set.of();
        }
    }

    private static boolean looksLikeEmbedding(String model) {
        String name = model.toLowerCase(Locale.ROOT);
        return name.contains("embed") || name.contains("bge") || name.contains("mxbai");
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
