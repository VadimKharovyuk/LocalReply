package dev.mailreply.service;

import dev.mailreply.config.AppProperties;
import dev.mailreply.domain.Category;
import dev.mailreply.domain.MailTriageRepository;
import dev.mailreply.dto.MailHeader;
import dev.mailreply.dto.ThreadMessage;
import dev.mailreply.dto.ThreadView;
import dev.mailreply.dto.TriageResult;
import dev.mailreply.llm.OllamaClient;
import dev.mailreply.mail.GmailClient;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Triage should classify from the Gmail snippet and only fetch a thread when it is empty.
 */
class TriageServiceTest {

    @Test
    void classifiesFromSnippetWithoutFetchingTheThread() {
        GmailClient gmail = mock(GmailClient.class);
        OllamaClient ollama = mock(OllamaClient.class);
        MailTriageRepository repository = mock(MailTriageRepository.class);

        MailHeader header = new MailHeader("m1", "t1", "Олена", "olena@example.com",
                "Рахунок", Instant.now(), "Короткий уривок про рахунок");
        when(gmail.listInbox(anyString(), anyInt(), anyMap())).thenReturn(List.of(header));
        when(repository.findAllById(anyList())).thenReturn(List.of());
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(ollama.chatJson(anyString(), anyString(), anyString(), anyMap(),
                eq(TriageResult.class), anyInt()))
                .thenReturn(new TriageResult(Category.CLIENT, 4, true, "Просить рахунок"));

        TriageService service = new TriageService(gmail, ollama, new Prefilter(properties()),
                repository, properties());
        var analyzed = service.analyzeNew("test-model");

        assertEquals(1, analyzed.size());
        assertEquals(Category.CLIENT, analyzed.get(0).getCategory());
        verify(gmail, never()).getThread(anyString());

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ollama).chatJson(anyString(), anyString(), prompt.capture(), anyMap(),
                eq(TriageResult.class), anyInt());
        assertTrue(prompt.getValue().contains("Короткий уривок про рахунок"),
                "the snippet should be sent to the model");
    }

    @Test
    void fallsBackToTheThreadWhenSnippetIsEmpty() {
        GmailClient gmail = mock(GmailClient.class);
        OllamaClient ollama = mock(OllamaClient.class);
        MailTriageRepository repository = mock(MailTriageRepository.class);

        MailHeader header = new MailHeader("m1", "t1", "Олена", "olena@example.com",
                "Рахунок", Instant.now(), "");
        when(gmail.listInbox(anyString(), anyInt(), anyMap())).thenReturn(List.of(header));
        when(gmail.getThread("t1")).thenReturn(new ThreadView("t1", "Рахунок", List.of(
                new ThreadMessage("m1", "Олена", "olena@example.com", Instant.now(),
                        "Повний текст листа", false))));
        when(repository.findAllById(anyList())).thenReturn(List.of());
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(ollama.chatJson(anyString(), anyString(), anyString(), anyMap(),
                eq(TriageResult.class), anyInt()))
                .thenReturn(new TriageResult(Category.NEEDS_REPLY, 3, true, "Питання"));

        TriageService service = new TriageService(gmail, ollama, new Prefilter(properties()),
                repository, properties());
        service.analyzeNew("test-model");

        verify(gmail).getThread("t1");
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ollama).chatJson(anyString(), anyString(), prompt.capture(), anyMap(),
                eq(TriageResult.class), anyInt());
        assertTrue(prompt.getValue().contains("Повний текст листа"));
    }

    private static AppProperties properties() {
        return new AppProperties(
                new AppProperties.Google(Path.of("client.json"), Path.of("tokens")),
                new AppProperties.Ollama("http://localhost:11434", "test-model", false, 2048, Duration.ofSeconds(5)),
                new AppProperties.Inbox("in:inbox", 10, 2000, 3000, 5),
                new AppProperties.Prefilter(List.of(), List.of()));
    }
}
