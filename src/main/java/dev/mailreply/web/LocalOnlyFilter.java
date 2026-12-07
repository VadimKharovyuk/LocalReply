package dev.mailreply.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Blocks cross-site requests to the local API and DNS-rebinding attacks.
 *
 * <p>Checks:
 * <ul>
 *   <li>Host header must be a loopback name (otherwise a malicious domain can rebind
 *       to 127.0.0.1 and reach this server).</li>
 *   <li>If an Origin header is present, it must also be loopback.</li>
 *   <li>State-changing requests must carry {@code X-Requested-With: XMLHttpRequest},
 *       which a cross-origin HTML form cannot set without a CORS preflight.</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LocalOnlyFilter extends OncePerRequestFilter {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1");
    private static final String AJAX_HEADER = "XMLHttpRequest";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!isLocalHost(request.getHeader("Host"))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Local access only");
            return;
        }

        String origin = request.getHeader("Origin");
        if (origin != null && !isLocalOrigin(origin)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Cross-origin request blocked");
            return;
        }

        if (!isSafeMethod(request.getMethod()) && !AJAX_HEADER.equals(request.getHeader("X-Requested-With"))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Missing X-Requested-With header");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private static boolean isSafeMethod(String method) {
        return "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method);
    }

    private static boolean isLocalHost(String hostHeader) {
        if (hostHeader == null || hostHeader.isBlank()) {
            return false;
        }
        String host = hostHeader.strip();
        if (host.startsWith("[")) {
            int end = host.indexOf(']');
            if (end <= 0) {
                return false;
            }
            host = host.substring(1, end);
        } else {
            int colon = host.indexOf(':');
            if (colon >= 0) {
                host = host.substring(0, colon);
            }
        }
        return LOCAL_HOSTS.contains(host.toLowerCase(Locale.ROOT));
    }

    private static boolean isLocalOrigin(String origin) {
        try {
            URI uri = URI.create(origin);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                return false;
            }
            String host = uri.getHost();
            if (host == null) {
                return false;
            }
            String hostWithPort = uri.getPort() > 0 ? host + ":" + uri.getPort() : host;
            return isLocalHost(hostWithPort);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
