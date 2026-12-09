package dev.mailreply.mail;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplyMimeTest {

    @Test
    void addsReOnlyOnce() {
        assertEquals("Re: LiqPay", ReplyMime.replySubject("LiqPay"));
        assertEquals("Re: LiqPay", ReplyMime.replySubject("Re: LiqPay"));
        assertEquals("RE: LiqPay", ReplyMime.replySubject("RE: LiqPay"));
    }

    @Test
    void buildsThreadedUtf8Reply() {
        String mime = ReplyMime.build("me@gmail.com", "maria@bank.ua", "Re: Оновлення LiqPay",
                "Добрий день, Маріє!\nДякую.", "<abc@mail>", "<first@mail>");

        assertTrue(mime.contains("To: maria@bank.ua\r\n"));
        assertTrue(mime.contains("In-Reply-To: <abc@mail>\r\n"));
        assertTrue(mime.contains("References: <first@mail> <abc@mail>\r\n"));
        assertTrue(mime.contains("Subject: =?UTF-8?B?"));
        assertTrue(mime.contains("Content-Type: text/plain; charset=UTF-8"));

        String body = mime.substring(mime.indexOf("\r\n\r\n") + 4).replace("\r\n", "");
        String decoded = new String(Base64.getDecoder().decode(body), StandardCharsets.UTF_8);
        assertEquals("Добрий день, Маріє!\r\nДякую.", decoded);
    }

    @Test
    void keepsAsciiSubjectReadableAndSplitsLongUnicodeSubjects() {
        assertEquals("Re: Hello", ReplyMime.encodeHeader("Re: Hello"));
        String encoded = ReplyMime.encodeHeader("Re: " + "дуже довга тема листа ".repeat(8));
        for (String line : encoded.split("\r\n")) {
            assertTrue(line.length() <= 76, "encoded word too long: " + line.length());
        }
    }

    @Test
    void rejectsHeaderInjection() {
        assertThrows(IllegalArgumentException.class, () ->
                ReplyMime.build("me@gmail.com", "a@b.ua\r\nBcc: x@y.ua", "s", "b", null, null));
        assertThrows(IllegalArgumentException.class, () ->
                ReplyMime.build("me@gmail.com", "a@b.ua", "hi\r\nBcc: x@y.ua", "b", null, null));
        assertThrows(IllegalArgumentException.class, () ->
                ReplyMime.build("me@gmail.com", "a@b.ua", "s", "b", "<id>\nBcc: x", null));
    }

    @Test
    void validatesAddresses() {
        assertTrue(ReplyMime.isEmail("maria@bank.ua"));
        assertFalse(ReplyMime.isEmail("Maria <maria@bank.ua>"));
        assertFalse(ReplyMime.isEmail("nobody"));
        assertFalse(ReplyMime.isEmail(null));
    }

    @Test
    void rawIsUnpaddedBase64Url() {
        String raw = ReplyMime.toRaw("Subject: ???>>>\r\n\r\nx");
        assertFalse(raw.contains("="));
        assertFalse(raw.contains("+"));
        assertFalse(raw.contains("/"));
    }
}
