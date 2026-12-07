package dev.mailreply.dto;

/**
 * Something the user has to do after reading a thread.
 *
 * @param task     what has to be done
 * @param deadline when, exactly as written in the thread; empty when none is given
 * @param amount   money or quantity involved; empty when none is given
 */
public record ActionItem(String task, String deadline, String amount) {
}
