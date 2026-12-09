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
    void newThreadIsMarkedUnreadFromGmailAndClearedWhenReadElsewhere() {
        GmailClient gmail = mock(GmailClient.class);
        OllamaClient ollama = mock(OllamaClient.class);
        MailTriageRepository repository = mock(MailTriageRepository.class);

        MailHeader header = new MailHeader("m1", "t1", "Олена", "olena@example.com",
                "Рахунок", Instant.now(), "Уривок", true);
        when(gmail.listInbox(anyString(), anyInt(), anyMap())).thenReturn(List.of(header));
        when(repository.findAllById(anyList())).thenReturn(List.of());
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(ollama.chatJson(anyString(), anyString(), anyString(), anyMap(),
                eq(TriageResult.class), anyInt()))
                .thenReturn(new TriageResult(Category.CLIENT, 4, true, "Просить рахунок"));

        TriageService service = new TriageService(gmail, ollama, new Prefilter(properties()),
                repository, properties());
        assertTrue(service.analyzeNew("test-model").get(0).isUnread());

        // Later Gmail no longer lists t1 as unread: the cached mark is cleared.
        var cached = new dev.mailreply.domain.MailTriage();
        cached.setThreadId("t1");
        cached.setUnread(true);
        when(repository.findAll()).thenReturn(List.of(cached));
        when(gmail.unreadThreadIds(anyString())).thenReturn(java.util.Set.of());
        service.analyzeNew("test-model");
        org.junit.jupiter.api.Assertions.assertFalse(cached.isUnread());
    }

    @Test
    void prefetchLoadsOnlyTheNewestUnreadThreadsUpToTheLimit() {
        GmailClient gmail = mock(GmailClient.class);
        MailTriageRepository repository = mock(MailTriageRepository.class);
        java.util.function.Function<String, dev.mailreply.domain.MailTriage> row = id -> {
            var r = new dev.mailreply.domain.MailTriage();
            r.setThreadId(id);
            r.setUnread(!id.startsWith("read"));
            return r;
        };
        when(repository.findAllByOrderByReceivedAtDescPriorityDesc())
                .thenReturn(List.of(row.apply("u1"), row.apply("read1"), row.apply("u2"), row.apply("u3")));

        TriageService service = new TriageService(gmail, mock(OllamaClient.class),
                new Prefilter(properties()), repository, properties());

        assertEquals(2, service.prefetchTop(2, () -> false));
        verify(gmail).getThread("u1");
        verify(gmail).getThread("u2");
        verify(gmail, never()).getThread("read1");
        verify(gmail, never()).getThread("u3");
        assertEquals(0, service.prefetchTop(0, () -> false));
    }

    @Test
    void prefetchStopsOnTheFirstGmailFailure() {
        GmailClient gmail = mock(GmailClient.class);
        MailTriageRepository repository = mock(MailTriageRepository.class);
        var a = new dev.mailreply.domain.MailTriage();
        a.setThreadId("a");
        a.setUnread(true);
        var b = new dev.mailreply.domain.MailTriage();
        b.setThreadId("b");
        b.setUnread(true);
        when(repository.findAllByOrderByReceivedAtDescPriorityDesc()).thenReturn(List.of(a, b));
        when(gmail.getThread("a")).thenThrow(new dev.mailreply.exception.GmailException("Read timed out"));

        TriageService service = new TriageService(gmail, mock(OllamaClient.class),
                new Prefilter(properties()), repository, properties());

        assertEquals(0, service.prefetchTop(5, () -> false));
        verify(gmail, never()).getThread("b");
    }

    @Test
    void openingAThreadClearsItsMark() {
        MailTriageRepository repository = mock(MailTriageRepository.class);
        var row = new dev.mailreply.domain.MailTriage();
        row.setThreadId("t1");
        row.setUnread(true);
        when(repository.findById("t1")).thenReturn(java.util.Optional.of(row));

        new TriageService(mock(GmailClient.class), mock(OllamaClient.class),
                new Prefilter(properties()), repository, properties()).markSeen("t1");

        org.junit.jupiter.api.Assertions.assertFalse(row.isUnread());
        verify(repository).save(row);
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
