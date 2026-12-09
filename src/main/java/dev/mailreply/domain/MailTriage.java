package dev.mailreply.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Cached triage result for one Gmail thread.
 *
 * <p>Only headers and the model-generated summary are persisted. Message bodies are
 * deliberately never stored.</p>
 */
@Entity
@Table(name = "mail_triage")
public class MailTriage {

    public MailTriage() {
    }

    public MailTriage(String threadId, String lastMessageId, String fromName, String fromEmail,
                      String subject, String model, Instant receivedAt, Instant analyzedAt,
                      Category category, int priority, boolean needsReply, String summary) {
        this.threadId = threadId;
        this.lastMessageId = lastMessageId;
        this.fromName = fromName;
        this.fromEmail = fromEmail;
        this.subject = subject;
        this.model = model;
        this.receivedAt = receivedAt;
        this.analyzedAt = analyzedAt;
        this.category = category;
        this.priority = priority;
        this.needsReply = needsReply;
        this.summary = summary;
    }

    @Id
    @Column(length = 255, nullable = false)
    private String threadId;

    @Column(length = 255)
    private String lastMessageId;

    @Column(length = 512)
    private String fromName;

    @Column(length = 320)
    private String fromEmail;

    @Column(length = 1000)
    private String subject;

    @Column(length = 100)
    private String model;

    private Instant receivedAt;

    private Instant analyzedAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private Category category;

    /**
     * 1 (ignore) .. 5 (urgent).
     */
    private int priority;

    private boolean needsReply;

    @Column(length = 1500)
    private String summary;

    /**
     * True while the thread is new to the user: Gmail says UNREAD and it has not been opened
     * here. It only goes true to false, except when a new message creates a fresh row.
     */
    @Column(columnDefinition = "boolean default false")
    private boolean unread;

// Getters

    public String getThreadId() {
        return threadId;
    }

    public String getLastMessageId() {
        return lastMessageId;
    }

    public String getFromName() {
        return fromName;
    }

    public String getFromEmail() {
        return fromEmail;
    }

    public String getSubject() {
        return subject;
    }

    public String getModel() {
        return model;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public Category getCategory() {
        return category;
    }

    public int getPriority() {
        return priority;
    }

    public boolean isNeedsReply() {
        return needsReply;
    }

    public String getSummary() {
        return summary;
    }

    public boolean isUnread() {
        return unread;
    }

// Setters

    public void setThreadId(String threadId) {
        this.threadId = threadId;
    }

    public void setLastMessageId(String lastMessageId) {
        this.lastMessageId = lastMessageId;
    }

    public void setFromName(String fromName) {
        this.fromName = fromName;
    }

    public void setFromEmail(String fromEmail) {
        this.fromEmail = fromEmail;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public void setAnalyzedAt(Instant analyzedAt) {
        this.analyzedAt = analyzedAt;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public void setNeedsReply(boolean needsReply) {
        this.needsReply = needsReply;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public void setUnread(boolean unread) {
        this.unread = unread;
    }
}
