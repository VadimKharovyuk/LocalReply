package dev.mailreply.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MailTriageRepository extends JpaRepository<MailTriage, String> {

    List<MailTriage> findAllByOrderByPriorityDescReceivedAtDesc();
}
