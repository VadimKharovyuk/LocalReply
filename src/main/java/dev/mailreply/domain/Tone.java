package dev.mailreply.domain;

/**
 * Reply tone. The label is embedded into the English prompt.
 */
public enum Tone {
    FORMAL("formal and polite"),
    NEUTRAL("neutral business"),
    FRIENDLY("friendly"),
    SHORT("as short as possible");

    private final String label;

    Tone(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
