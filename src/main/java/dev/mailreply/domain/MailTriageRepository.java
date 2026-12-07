package dev.mailreply.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MailTriageRepository extends JpaRepository<MailTriage, String> {

    List<MailTriage> findAllByOrderByReceivedAtDescPriorityDesc();

    /** Delete triage entries whose threadId is not in the given list (i.e. the user deleted them in Gmail). */
    void deleteAllByThreadIdNotIn(List<String> threadIds);
}
