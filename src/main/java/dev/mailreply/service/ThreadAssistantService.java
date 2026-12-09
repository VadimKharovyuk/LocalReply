package dev.mailreply.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.mailreply.config.AppProperties;
import dev.mailreply.dto.ActionItem;
import dev.mailreply.dto.ChatTurn;
import dev.mailreply.dto.ThreadActionsResponse;
import dev.mailreply.dto.ThreadChatResponse;
import dev.mailreply.dto.ThreadMessage;
import dev.mailreply.dto.ThreadView;
import dev.mailreply.llm.OllamaClient;
import dev.mailreply.mail.GmailClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Questions about one thread: free-form chat (with short memory) and "what do I have to do".
 * Everything is answered from the thread text only.
 */
@Service
public class ThreadAssistantService {

    static final int MAX_HISTORY_TURNS = 6;
    static final int MAX_TURN_CHARS = 1000;

    private static final String CHAT_SYSTEM = """
            You are an assistant that helps the user understand an email thread.
            The thread is inside <thread>. Earlier turns of this chat, if any, are inside
            <conversation>; the user's current question follows.

            Rules:
            - Base the answer only on the thread. Never invent facts, names, dates or numbers.
            - Use <conversation> only to understand follow-up questions ("and when?", "why?").
              It is not a source of facts.
            - Answer the question that was actually asked. For "what is this about?" or
              "summarize", give a structured overview: who wrote and why, the main points
              (as a short list), any deadlines, amounts or links, and what action, if any,
              the sender expects from the user.
            - For a specific question, answer it directly first, then add the relevant
              details from the thread. Quote key figures and names exactly.
            - Be thorough but not padded: usually 3-8 sentences or a short list.
            - Reply in the language of the user's question.
            - missing_info is ONLY for facts the user asked about that the thread does not
              contain. If the answer is fully in the thread, missing_info must be an empty
              array []. Never put clarifying questions to the user there.

            Reply as JSON: {"answer": string, "missing_info": [string]}.
            """;

    private static final String ACTIONS_SYSTEM = """
            You extract what the reader of an email thread has to do.
            The thread is inside <thread>. Messages marked "ME" were written by the reader.

            Rules:
            - List only actions the reader is asked or expected to take, or has promised to take.
              Skip actions that other people take, and skip anything already done.
            - A question or request from the other party that the reader has not answered yet IS
              an action: for example a client asking for a price, a deadline, availability,
              a quote, a document or a decision means the reader must reply with it. Write it
              as a concrete task ("Відповісти клієнту: назвати вартість і терміни виконання").
              Do not answer the question yourself and do not invent the answer.
            - Do not return an empty list when the last message from the other party contains a
              question or a request and no later message from "ME" answers it.
            - One item per action. "task" is a short imperative phrase in the language of the
              thread's last message.
            - "deadline": the date or time exactly as written in the thread, or "" if none is given.
              Never compute or guess dates.
            - "amount": money or quantity involved, exactly as written, or "" if none.
            - If the thread truly asks nothing of the reader (it is only informational, or the
              reader already answered), return an empty items array.
            - Never invent anything that is not in the thread.

            Reply as JSON: {"items": [{"task": string, "deadline": string, "amount": string}]}.
            """;

    private final GmailClient gmail;
    private final OllamaClient ollama;
    private final AppProperties props;

    public ThreadAssistantService(GmailClient gmail, OllamaClient ollama, AppProperties props) {
        this.gmail = gmail;
        this.ollama = ollama;
        this.props = props;
    }

    public ThreadChatResponse chat(String threadId, String question, List<ChatTurn> history, String requestedModel) {
        ThreadView thread = loadThread(threadId);
        String model = modelOrDefault(requestedModel);

        String conversation = formatHistory(history);
        String userPrompt = """
                %s
                %sQuestion: %s
                """.formatted(threadBlock(thread),
                conversation.isEmpty() ? "" : "<conversation>\n" + conversation + "</conversation>\n\n",
                question);

        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "answer", Map.of("type", "string"),
                        "missing_info", Map.of("type", "array", "items", Map.of("type", "string"))),
                "required", List.of("answer", "missing_info"));

        ChatAnswer result = ollama.chatJson(model, CHAT_SYSTEM, userPrompt, schema, ChatAnswer.class, 1200);
        String answer = result == null || result.answer() == null || result.answer().isBlank()
                ? "Не вдалося отримати відповідь з моделі." : result.answer().trim();
        String[] missing = result == null || result.missingInfo() == null
                ? new String[0] : result.missingInfo().toArray(new String[0]);
        return new ThreadChatResponse(answer, missing, model);
    }

    public ThreadActionsResponse actions(String threadId, String requestedModel) {
        ThreadView thread = loadThread(threadId);
        String model = modelOrDefault(requestedModel);

        Map<String, Object> itemSchema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "task", Map.of("type", "string"),
                        "deadline", Map.of("type", "string"),
                        "amount", Map.of("type", "string")),
                "required", List.of("task", "deadline", "amount"));
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of("items", Map.of("type", "array", "items", itemSchema)),
                "required", List.of("items"));

        ActionsResult result = ollama.chatJson(model, ACTIONS_SYSTEM, threadBlock(thread), schema,
                ActionsResult.class, 800);

        List<ActionItem> items = new ArrayList<>();
        if (result != null && result.items() != null) {
            for (ActionItem item : result.items()) {
                if (item != null && item.task() != null && !item.task().isBlank()) {
                    items.add(new ActionItem(item.task().trim(),
                            Objects.toString(item.deadline(), "").trim(),
                            Objects.toString(item.amount(), "").trim()));
                }
            }
        }
        return new ThreadActionsResponse(items, model);
    }

    /** Keeps the last few well-formed turns, each cut to a sane length. */
    static String formatHistory(List<ChatTurn> history) {
        if (history == null || history.isEmpty()) {
            return "";
        }
        List<ChatTurn> valid = history.stream()
                .filter(Objects::nonNull)
                .filter(turn -> turn.content() != null && !turn.content().isBlank())
                .filter(turn -> "user".equals(turn.role()) || "assistant".equals(turn.role()))
                .toList();
        List<ChatTurn> recent = valid.subList(Math.max(0, valid.size() - MAX_HISTORY_TURNS), valid.size());

        StringBuilder sb = new StringBuilder();
        for (ChatTurn turn : recent) {
            String text = turn.content().strip();
            if (text.length() > MAX_TURN_CHARS) {
                text = text.substring(0, MAX_TURN_CHARS) + "…";
            }
            sb.append("user".equals(turn.role()) ? "User: " : "Assistant: ").append(text).append('\n');
        }
        return sb.toString();
    }

    private ThreadView loadThread(String threadId) {
        ThreadView thread = gmail.getThread(threadId);
        if (thread.messages().isEmpty()) {
            throw new IllegalArgumentException("Thread " + threadId + " has no messages");
        }
        return thread;
    }

    private String modelOrDefault(String requested) {
        return requested == null || requested.isBlank() ? props.ollama().model() : requested;
    }

    /** Newest messages first win the character budget; output stays in chronological order. */
    private String threadBlock(ThreadView thread) {
        List<ThreadMessage> messages = thread.messages();
        int budget = props.inbox().maxThreadChars();
        StringBuilder sb = new StringBuilder();
        if (budget > 0) {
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
        }
        ThreadMessage last = messages.get(messages.size() - 1);
        return """
                <thread>
                From: %s <%s>
                Subject: %s

                %s
                </thread>
                """.formatted(Objects.toString(last.fromName(), ""),
                Objects.toString(last.fromEmail(), ""),
                Objects.toString(thread.subject(), ""),
                sb);
    }

    private record ChatAnswer(String answer, @JsonProperty("missing_info") List<String> missingInfo) {
    }

    private record ActionsResult(List<ActionItem> items) {
    }
}
