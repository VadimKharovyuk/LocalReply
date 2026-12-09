package dev.mailreply.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LanguageHintTest {

    @Test
    void detectsUkrainian() {
        assertEquals("Ukrainian", LanguageHint.detect("Вадиме, зорієнтуйте, будь ласка, коли зможете оновити інформацію?"));
    }

    @Test
    void detectsRussian() {
        assertEquals("Russian", LanguageHint.detect("Здравствуйте, когда вы сможете обновить информацию на сайте?"));
    }

    @Test
    void detectsEnglish() {
        assertEquals("English", LanguageHint.detect("Hello, could you update the information on the site?"));
    }

    @Test
    void unclearOrTooShortIsNull() {
        assertNull(LanguageHint.detect("ok"));
        assertNull(LanguageHint.detect(null));
    }
}
