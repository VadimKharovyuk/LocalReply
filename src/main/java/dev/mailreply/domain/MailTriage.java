package dev.mailreply.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Cached triage result for one Gmail thread.
 *
 * <p>Only headers and the model-generated summary are persisted. Message bodies are
 * deliberately never stored.</p>
 */
@Entity
@Table(name = "mail_triage")
@Getter
@Setter
@NoArgsConstructor
public class MailTriage {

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
}
