package dev.mailreply.mapper;

import dev.mailreply.domain.MailTriage;
import dev.mailreply.dto.MailTriageDto;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps the persistence entity to the public API DTO.
 */
@Component
public class MailTriageMapper {

    public MailTriageDto toDto(MailTriage entity) {
        return new MailTriageDto(
                entity.getThreadId(),
                entity.getLastMessageId(),
                entity.getFromName(),
                entity.getFromEmail(),
                entity.getSubject(),
                entity.getModel(),
                entity.getReceivedAt(),
                entity.getAnalyzedAt(),
                entity.getCategory(),
                entity.getPriority(),
                entity.isNeedsReply(),
                entity.getSummary(),
                entity.isUnread());
    }

    public List<MailTriageDto> toDto(List<MailTriage> entities) {
        return entities.stream().map(this::toDto).toList();
    }
}
