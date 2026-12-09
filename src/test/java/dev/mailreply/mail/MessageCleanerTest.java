package dev.mailreply.mail;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MessageCleanerTest {

    private final MessageCleaner cleaner = new MessageCleaner();

    @Test
    void removesQuotedHistoryAfterReplyHeader() {
        String raw = """
                Hello, thanks for the update!

                On Mon, Jan 1, 2024 at 10:00 AM John Doe <john@example.com> wrote:
                > old quoted text
                """;

        assertEquals("Hello, thanks for the update!", cleaner.clean(raw, 1000));
    }

    @Test
    void removesQuotedLinesWithoutHeader() {
        String raw = "Line one\n> quoted\nLine two";

        assertEquals("Line one\nLine two", cleaner.clean(raw, 1000));
    }

    @Test
    void truncatesLongText() {
        assertEquals("abcd\n[…truncated]", cleaner.clean("abcdefghij", 4));
    }

    @Test
    void handlesNullAndBlank() {
        assertEquals("", cleaner.clean(null, 100));
        assertEquals("", cleaner.clean("   \n ", 100));
    }

    @Test
    void removesWrappedGmailHeaderAndSignatureWithDisclaimer() {
        String raw = """
                Вадиме, зорієнтуйте, будь ласка, коли зможете оновити інформацію?

                вт, 24 нояб. 2026 г. в 16:52, Марія <
                marija@example.ua>:

                > Добрий день.

                --

                З повагою, Марія

                This email and any files transmitted with it are confidential information.
                """;

        assertEquals("Вадиме, зорієнтуйте, будь ласка, коли зможете оновити інформацію?",
                cleaner.clean(raw, 1000));
    }

    @Test
    void cutsEverythingAfterSignatureDelimiter() {
        assertEquals("Thanks!", cleaner.clean("Thanks!\n-- \nJohn\nCEO", 1000));
    }
}
