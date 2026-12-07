package dev.mailreply.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the service UI at {@code /app}. The landing page lives at {@code /}
 * ({@code static/index.html}), the application itself in {@code static/app.html}.
 */
@Controller
public class PageController {

    @GetMapping("/app")
    public String app() {
        return "forward:/app.html";
    }
}
