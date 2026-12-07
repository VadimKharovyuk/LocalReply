package dev.mailreply.web;

import dev.mailreply.config.AppProperties;
import dev.mailreply.domain.Tone;
import dev.mailreply.dto.AnalyzeJobDto;
import dev.mailreply.dto.AnalyzeRequest;
import dev.mailreply.dto.MailTriageDto;
import dev.mailreply.dto.ModelsDto;
import dev.mailreply.dto.ReplyDraft;
import dev.mailreply.dto.ReplyRequest;
import dev.mailreply.dto.StatusDto;
import dev.mailreply.dto.ThreadChatRequest;
import dev.mailreply.dto.ThreadChatResponse;
import dev.mailreply.dto.ThreadView;
import dev.mailreply.dto.ThreadMessage;
import dev.mailreply.llm.OllamaClient;
import java.util.Objects;
import dev.mailreply.mail.GmailClient;
import dev.mailreply.mail.GoogleAuthService;
import dev.mailreply.mapper.MailTriageMapper;
import dev.mailreply.service.AnalyzeJobService;
import dev.mailreply.service.ReplyService;
import dev.mailreply.service.TriageService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Local JSON API consumed by {@code static/index.html}.
 */
@RestController
@RequestMapping("/api")
public class ApiController {

    private final GoogleAuthService auth;
    private final GmailClient gmail;
    private final TriageService triage;
    private final AnalyzeJobService analyzeJobs;
    private final ReplyService replies;
    private final MailTriageMapper mapper;
    private final OllamaClient ollama;
    private final AppProperties props;

    public ApiController(GoogleAuthService auth,
                         GmailClient gmail,
                         TriageService triage,
                         AnalyzeJobService analyzeJobs,
                         ReplyService replies,
                         MailTriageMapper mapper,
                         OllamaClient ollama,
                         AppProperties props) {
        this.auth = auth;
        this.gmail = gmail;
        this.triage = triage;
        this.analyzeJobs = analyzeJobs;
        this.replies = replies;
        this.mapper = mapper;
        this.ollama = ollama;
        this.props = props;
    }

    @GetMapping("/status")
    public StatusDto status() {
        return new StatusDto(auth.isAuthorized(), auth.isConfigured(), props.ollama().model());
    }

    /**
     * Disconnects the Gmail account: removes local OAuth tokens and cached summaries
     * so the user can sign in with a different account.
     */
    @PostMapping("/auth/logout")
    public StatusDto logout() {
        analyzeJobs.cancelCurrent();
        auth.logout();
        gmail.forgetSession();
        triage.clearCache();
        return status();
    }

    @GetMapping("/models")
    public ModelsDto models() {
        return new ModelsDto(props.ollama().model(), ollama.listModels());
    }

    @GetMapping("/inbox")
    public List<MailTriageDto> inbox() {
        return mapper.toDto(triage.cached());
    }

    @PostMapping("/inbox/analyze")
    public AnalyzeJobDto analyze(@RequestBody(required = false) AnalyzeRequest request) {
        return analyzeJobs.start(request == null ? null : request.model());
    }

    /**
     * Latest analysis run so the UI can resume polling after a page reload.
     */
    @GetMapping("/inbox/analyze")
    public AnalyzeJobDto analyzeLatest() {
        return analyzeJobs.latest();
    }

    @GetMapping("/inbox/analyze/{jobId}")
    public AnalyzeJobDto analyzeStatus(@PathVariable String jobId) {
        return analyzeJobs.get(jobId);
    }

    @PostMapping("/inbox/analyze/{jobId}/cancel")
    public AnalyzeJobDto cancelAnalyze(@PathVariable String jobId) {
        return analyzeJobs.cancel(jobId);
    }

    @GetMapping("/threads/{id}")
    public ThreadView thread(@PathVariable String id) {
        return gmail.getThread(id);
    }

    @PostMapping("/threads/{id}/reply")
    public ReplyDraft reply(@PathVariable String id, @Valid @RequestBody ReplyRequest request) {
        Tone tone = request.tone() == null ? Tone.NEUTRAL : request.tone();
        return replies.generate(id, request.notes(), tone, request.language(), request.model());
    }

    /**
     * Sends a chat message about a thread and gets an answer based on the thread content.
     * The bot uses only the thread data (no invented facts). If information is missing,
     * it returns it in missingInfo.
     */
    @PostMapping("/threads/{id}/chat")
    public ThreadChatResponse chat(@PathVariable String id, @RequestBody ThreadChatRequest request) {
        ThreadView thread = gmail.getThread(id);
        if (thread.messages().isEmpty()) {
            throw new IllegalArgumentException("Thread " + id + " has no messages");
        }
        String model = props.ollama().model();

        String system = """
                You are a helpful assistant that answers questions based strictly on the
                email thread inside <thread>. Use only facts found there. If information is
                missing, do not guess: put a short question in missing_info and insert [clarify]
                in the answer text. Write concisely, in the language of the last message.
                """;

        String history = "";
        int budget = props.inbox().maxThreadChars();
        List<ThreadMessage> messages = thread.messages();
        if (budget > 0 && !messages.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            int used = 0;
            for (int i = messages.size() - 1; i >= 0; i--) {
                ThreadMessage message = messages.get(i);
                String block = String.format("[%s] %s (%s):\n%s\n",
                        message.date(),
                        message.fromMe() ? "ME" : message.fromName(),
                        message.fromMe() ? "me" : "other party",
                        message.text());
                if (used + block.length() > budget && sb.length() > 0) {
                    break;
                }
                sb.insert(0, block);
                used += block.length();
            }
            history = sb.toString();
        }

        String userPrompt = """
                <thread>
                From: %s <%s>
                Subject: %s
                
                %s
                </thread>
                
                Question: %s
                """.formatted(
                Objects.toString(thread.messages().get(thread.messages().size() - 1).fromName(), ""),
                Objects.toString(thread.messages().get(thread.messages().size() - 1).fromEmail(), ""),
                Objects.toString(thread.subject(), ""),
                history,
                request.message());

        String answer = ollama.chatJson(model, system, userPrompt, null, String.class, 500);
        if (answer == null || answer.isBlank()) {
            answer = "Не вдалося отримати відповідь з моделі.";
        }

        // Simple extraction of missing_info if the answer contains [clarify]
        String[] missingInfo = new String[0];
        if (answer.contains("[clarify]")) {
            int idx = answer.indexOf("[clarify]");
            String before = answer.substring(0, idx).trim();
            String after = answer.substring(idx + 9).trim();
            String combined = before + " " + after;
            missingInfo = combined.isEmpty() ? new String[0] : new String[]{combined};
            // Remove [clarify] from the final answer
            answer = answer.replace("[clarify]", "").trim();
        }

        return new ThreadChatResponse(answer, missingInfo, model);
    }
}

