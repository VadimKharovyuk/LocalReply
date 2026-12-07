package dev.mailreply.web;

import dev.mailreply.mail.GoogleAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Starts the Google OAuth dance and handles the loopback redirect.
 */
@Controller
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final GoogleAuthService auth;

    public AuthController(GoogleAuthService auth) {
        this.auth = auth;
    }

    @GetMapping("/auth/login")
    public String login() {
        try {
            return "redirect:" + auth.authUrl();
        } catch (RuntimeException e) {
            log.warn("Cannot start Google login: {}", e.getMessage());
            return redirectWithError(e.getMessage());
        }
    }

    @GetMapping("/auth/callback")
    public String callback(@RequestParam(required = false) String code,
                           @RequestParam(required = false) String state,
                           @RequestParam(required = false) String error) {
        if (error != null && !error.isBlank()) {
            return redirectWithError("Google authorization was rejected: " + error);
        }
        if (code == null || code.isBlank()) {
            return redirectWithError("Google did not return an authorization code.");
        }
        try {
            auth.handleCallback(code, state);
            return "redirect:/app?authorized=1";
        } catch (Exception e) {
            log.warn("Google OAuth callback failed: {}", e.getMessage());
            return redirectWithError(e.getMessage());
        }
    }

    private static String redirectWithError(String message) {
        String safeMessage = message == null || message.isBlank() ? "Unknown authorization error" : message;
        return "redirect:/app?error=" + URLEncoder.encode(safeMessage, StandardCharsets.UTF_8);
    }
}
