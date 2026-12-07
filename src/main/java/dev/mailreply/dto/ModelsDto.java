package dev.mailreply.dto;

import java.util.List;

/**
 * Models available in the local Ollama instance plus the configured default.
 */
public record ModelsDto(String defaultModel, List<OllamaModelDto> models) {

    public ModelsDto {
        models = models == null ? List.of() : List.copyOf(models);
    }
}
