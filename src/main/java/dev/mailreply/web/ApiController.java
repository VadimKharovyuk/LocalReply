package dev.mailreply.web;

import dev.mailreply.config.AppProperties;
import dev.mailreply.domain.Tone;
import dev.mailreply.dto.AnalyzeJobDto;
import dev.mailreply.dto.AnalyzeRequest;
import dev.mailreply.dto.MailTriageDto;
import dev.mailreply.dto.ModelsDto;
import dev.mailreply.dto.ReplyDraft;
import dev.mailreply.dto.ReplyRequest;
import dev.mailreply.dto.ReplyTarget;
import dev.mailreply.dto.SendReplyRequest;
import dev.mailreply.dto.SendReplyResponse;
import dev.mailreply.dto.StatusDto;
import dev.mailreply.dto.DigestDto;
import dev.mailreply.dto.ThreadActionsResponse;
import dev.mailreply.dto.ThreadChatRequest;
import dev.mailreply.dto.ThreadChatResponse;
import dev.mailreply.dto.ThreadView;
import dev.mailreply.llm.OllamaClient;
import dev.mailreply.mail.GmailClient;
import dev.mailreply.mail.GoogleAuthService;
import dev.mailreply.mapper.MailTriageMapper;
import dev.mailreply.service.AnalyzeJobService;
import dev.mailreply.service.DigestService;
import dev.mailreply.service.ReplyService;
import dev.mailreply.service.ThreadAssistantService;
import dev.mailreply.service.TriageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
    private final ThreadAssistantService assistant;
    private final DigestService digest;

    public ApiController(GoogleAuthService auth,
                         GmailClient gmail,
                         TriageService triage,
                         AnalyzeJobService analyzeJobs,
                         ReplyService replies,
                         MailTriageMapper mapper,
                         OllamaClient ollama,
                         AppProperties props,
                         ThreadAssistantService assistant,
                         DigestService digest) {
        this.auth = auth;
        this.gmail = gmail;
        this.triage = triage;
        this.analyzeJobs = analyzeJobs;
        this.replies = replies;
        this.mapper = mapper;
        this.ollama = ollama;
        this.props = props;
        this.assistant = assistant;
        this.digest = digest;
    }

    @GetMapping("/status")
    public StatusDto status() {
        return new StatusDto(auth.isAuthorized(), auth.isConfigured(), props.ollama().model(),
                props.google().writeEnabled());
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

    /** The user opened the thread in the UI: it stops being "new" in the local list. */
    @PostMapping("/threads/{id}/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@PathVariable String id) {
        triage.markSeen(id);
    }

    @PostMapping("/threads/{id}/reply")
    public ReplyDraft reply(@PathVariable String id, @Valid @RequestBody ReplyRequest request) {
        Tone tone = request.tone() == null ? Tone.NEUTRAL : request.tone();
        return replies.generate(id, request.notes(), tone, request.language(), request.model());
    }

    /**
     * Answers a question about a thread using only the thread text and, for follow-ups,
     * the last few turns sent by the UI.
     */
    @PostMapping("/threads/{id}/chat")
    public ThreadChatResponse chat(@PathVariable String id, @Valid @RequestBody ThreadChatRequest request) {
        return assistant.chat(id, request.message(), request.history(), request.model());
    }

    /** Tasks, deadlines and amounts the reader has to deal with. */
    @PostMapping("/threads/{id}/actions")
    public ThreadActionsResponse actions(@PathVariable String id,
                                         @RequestBody(required = false) AnalyzeRequest request) {
        return assistant.actions(id, request == null ? null : request.model());
    }

    /** Overview of recent threads built from the cache; {@code hours} is clamped to 1..336. */
    @GetMapping("/digest")
    public DigestDto digest(@RequestParam(defaultValue = "24") int hours) {
        return digest.build(hours);
    }

    /** Recipient and subject a reply would use; shown in the confirmation dialog. */
    @GetMapping("/threads/{id}/reply-target")
    public ReplyTarget replyTarget(@PathVariable String id) {
        return gmail.replyTarget(id);
    }

    /**
     * Sends the reply the user wrote or approved. Only on an explicit confirmation, and only
     * to the recipient the server itself derives from the thread.
     */
    @PostMapping("/threads/{id}/send")
    public SendReplyResponse send(@PathVariable String id, @Valid @RequestBody SendReplyRequest request) {
        if (!request.confirm()) {
            throw new IllegalArgumentException("Sending requires explicit confirmation");
        }
        ReplyTarget target = gmail.replyTarget(id);
        if (!target.to().equalsIgnoreCase(request.to().strip())) {
            throw new IllegalArgumentException("The recipient changed; reopen the thread and try again");
        }
        String messageId = gmail.sendReply(id, request.body());
        return new SendReplyResponse(target.to(), target.subject(), messageId);
    }

    /** Moves the thread to Gmail Trash (recoverable) and drops it from the local cache. */
    @PostMapping("/threads/{id}/trash")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void trash(@PathVariable String id) {
        gmail.trashThread(id);
        triage.evict(id);
    }

    @PostMapping("/threads/{id}/untrash")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void untrash(@PathVariable String id) {
        gmail.untrashThread(id);
    }
}
