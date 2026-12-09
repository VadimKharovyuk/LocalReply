package dev.mailreply.mail;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.store.FileDataStoreFactory;
import com.google.api.services.gmail.GmailScopes;
import dev.mailreply.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Owns the OAuth 2.0 flow for a Google "Desktop app" client.
 *
 * <p>The flow is initialized lazily so the application can start (and show setup
 * instructions) before {@code client_secret.json} exists. By default only the read-only
 * Gmail scope is requested, so the assistant can never send or modify mail. With
 * {@code app.google.write-enabled=true} the {@code gmail.modify} scope is requested
 * instead, which allows sending a reply and moving threads to Trash (never permanent
 * deletion).</p>
 */
@Service
public class GoogleAuthService {

    private static final Logger log = LoggerFactory.getLogger(GoogleAuthService.class);
    private static final String USER = "user";

    private final AppProperties props;
    private final String redirectUri;

    private final List<String> scopes;

    private volatile GoogleAuthorizationCodeFlow flow;
    private volatile String state;

    public GoogleAuthService(AppProperties props, @Value("${server.port:8080}") int port) {
        this.props = props;
        this.scopes = props.google().writeEnabled()
                ? List.of(GmailScopes.GMAIL_MODIFY)
                : List.of(GmailScopes.GMAIL_READONLY);
        this.redirectUri = "http://localhost:" + port + "/auth/callback";
    }

    /**
     * True when {@code client_secret.json} is present on disk.
     */
    public boolean isConfigured() {
        Path secret = props.google().clientSecretFile();
        return secret != null && Files.isRegularFile(secret);
    }

    /**
     * Builds the Google consent URL. The random {@code state} protects the callback.
     */
    public String authUrl() {
        GoogleAuthorizationCodeFlow initialized = flow();
        state = UUID.randomUUID().toString();
        return initialized.newAuthorizationUrl()
                .setRedirectUri(redirectUri)
                .setState(state)
                .build();
    }

    /**
     * Exchanges the authorization code for tokens and stores them under the tokens directory.
     */
    public void handleCallback(String code, String receivedState) {
        String expectedState = state;
        state = null;
        if (expectedState == null || !Objects.equals(expectedState, receivedState)) {
            throw new IllegalStateException("Invalid OAuth state. Start the login again.");
        }
        try {
            var token = flow().newTokenRequest(code).setRedirectUri(redirectUri).execute();
            flow().createAndStoreCredential(token, USER);
            log.info("Gmail authorization completed");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to exchange the Google authorization code: " + e.getMessage(), e);
        }
    }

    /**
     * Returns the stored credential, or {@code null} when the user has not logged in yet.
     */
    public Credential credential() throws java.io.IOException {
        return flow().loadCredential(USER);
    }

    /**
     * Best-effort check used by the UI. Refreshes an expiring access token when possible.
     */
    public boolean isAuthorized() {
        if (!isConfigured()) {
            return false;
        }
        try {
            Credential credential = credential();
            if (credential == null) {
                return false;
            }
            Long expiresIn = credential.getExpiresInSeconds();
            if (credential.getAccessToken() == null || (expiresIn != null && expiresIn <= 60)) {
                return credential.refreshToken();
            }
            return true;
        } catch (Exception e) {
            log.debug("Gmail authorization is not usable: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Forgets the Gmail account by deleting the locally stored OAuth tokens.
     *
     * <p>Works even when the OAuth flow was never initialized (for example after
     * {@code client_secret.json} was removed), so the user can always log out.</p>
     */
    public void logout() {
        state = null;
        Path tokensDir = props.google().tokensDir();
        if (tokensDir == null) {
            return;
        }
        try {
            if (flow != null) {
                flow.getCredentialDataStore().clear();
            }
            deleteTokenFiles(tokensDir);
            log.info("Local Google authorization removed");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Failed to remove stored Google tokens: " + e.getMessage(), e);
        }
    }

    private static void deleteTokenFiles(Path dir) throws java.io.IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var files = Files.list(dir)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Files.deleteIfExists(file);
            }
        }
    }

    private GoogleAuthorizationCodeFlow flow() {
        GoogleAuthorizationCodeFlow current = flow;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (flow != null) {
                return flow;
            }
            Path secretFile = props.google().clientSecretFile();
            if (secretFile == null || !Files.isRegularFile(secretFile)) {
                throw new IllegalStateException(
                        "Google OAuth client secret not found at " + secretFile
                                + ". Create a Desktop app OAuth client in Google Cloud and save it as "
                                + "credentials/client_secret.json (see README).");
            }
            try (var reader = Files.newBufferedReader(secretFile, StandardCharsets.UTF_8)) {
                GoogleClientSecrets secrets = GoogleClientSecrets.load(GsonFactory.getDefaultInstance(), reader);
                Path tokensDir = props.google().tokensDir();
                Files.createDirectories(tokensDir);
                flow = new GoogleAuthorizationCodeFlow.Builder(
                        new NetHttpTransport(),
                        GsonFactory.getDefaultInstance(),
                        secrets,
                        scopes)
                        .setDataStoreFactory(new FileDataStoreFactory(tokensDir.toFile()))
                        .setAccessType("offline")
                        .build();
                return flow;
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Failed to initialize Google OAuth: " + e.getMessage(), e);
            }
        }
    }
}
