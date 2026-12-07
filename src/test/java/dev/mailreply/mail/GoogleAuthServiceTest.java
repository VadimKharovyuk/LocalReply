package dev.mailreply.mail;

import dev.mailreply.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Logout must remove OAuth tokens even when the OAuth flow was never initialized.
 */
class GoogleAuthServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void logoutDeletesStoredCredentialFiles() throws IOException {
        Path tokensDir = tempDir.resolve("tokens");
        Files.createDirectories(tokensDir);
        Path credential = tokensDir.resolve("StoredCredential");
        Files.writeString(credential, "{\"access_token\":\"secret\"}");

        GoogleAuthService auth = new GoogleAuthService(properties(tokensDir), 1034);

        auth.logout();

        assertFalse(Files.exists(credential), "stored credential should be deleted");
        assertTrue(Files.isDirectory(tokensDir), "tokens directory itself should stay");
    }

    @Test
    void logoutIsSafeWhenTokensDirectoryDoesNotExist() {
        Path missing = tempDir.resolve("missing");

        GoogleAuthService auth = new GoogleAuthService(properties(missing), 1034);

        auth.logout();

        assertFalse(Files.exists(missing));
    }

    @Test
    void logoutKeepsUnrelatedDirectories() throws IOException {
        Path tokensDir = tempDir.resolve("tokens");
        Path nested = tokensDir.resolve("nested");
        Files.createDirectories(nested);
        Files.writeString(tokensDir.resolve("StoredCredential"), "{}");

        GoogleAuthService auth = new GoogleAuthService(properties(tokensDir), 1034);

        auth.logout();

        assertTrue(Files.isDirectory(nested));
        try (var files = Files.list(tokensDir)) {
            assertEquals(1, files.count(), "only the nested directory should remain");
        }
    }

    private static AppProperties properties(Path tokensDir) {
        return new AppProperties(
                new AppProperties.Google(tokensDir.resolve("client_secret.json"), tokensDir),
                new AppProperties.Ollama("http://localhost:11434", "gemma3:4b", false, 4096, null),
                new AppProperties.Inbox("in:inbox newer_than:7d", 50, 2000, 6000, 20),
                new AppProperties.Prefilter(null, null));
    }
}
