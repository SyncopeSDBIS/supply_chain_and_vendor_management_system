package ro.uaic.feaa.sdbis.supplychain.securitate;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Filtru Anti-Abuz / Rate Limiting bazat pe Token Bucket (ADR-008, FIX SEC-04).
 * Limits requests per client IP to safeguard the system against DoS / abuse.
 * 
 * ARCHITECTURAL NOTE FOR DISTRIBUTED SCALING:
 * In clustered / multi-instance environments (Kubernetes, Docker Swarm), this in-memory mechanism
 * is complemented/delegated to a centralized Redis store (via Redis RateLimiter / Token Bucket Lua script)
 * sau la nivel de Ingress / API Gateway (Envoy, Kong, AWS ALB).
 */
@Component
@Order(1)
public class RateLimitingFilter implements Filter {

    private static final int MAX_REQUESTS_PER_MINUTE = 300;
    private static final int MAX_TRACKED_CLIENTS = 10_000;

    @Value("${security.rate-limit.auth-per-minute:15}")
    private int maxAuthRequestsPerMinute = 15;

    private Set<String> trustedProxies = Set.of("127.0.0.1", "0:0:0:0:0:0:0:1", "localhost");

    @Value("${security.rate-limit.trusted-proxies:127.0.0.1,0:0:0:0:0:0:0:1,localhost}")
    public void setTrustedProxies(String rawProxies) {
        if (rawProxies == null || rawProxies.isBlank()) {
            this.trustedProxies = Set.of();
            return;
        }
        this.trustedProxies = Arrays.stream(rawProxies.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toLowerCase)
                .collect(Collectors.toUnmodifiableSet());
    }

    private final ConcurrentHashMap<String, RequestCounter> requestCounts = new ConcurrentHashMap<>();
    private final AtomicLong lastCleanupMinute = new AtomicLong(0);

    private static class RequestCounter {
        final long windowStart;
        final AtomicInteger count;

        RequestCounter(long windowStart) {
            this.windowStart = windowStart;
            this.count = new AtomicInteger(1);
        }
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String uri = httpRequest.getRequestURI();

        // Nu limitam rutele interne de monitorizare sau Swagger
        if (uri.startsWith("/actuator") || uri.startsWith("/swagger") || uri.startsWith("/v3/api-docs")
                || uri.startsWith("/h2-console")) {
            chain.doFilter(request, response);
            return;
        }

        String clientIp = getClientIp(httpRequest);
        boolean isAuthEndpoint = PublicEndpoints.isAuthRateLimitedUri(uri);
        int bucketLimit = isAuthEndpoint ? maxAuthRequestsPerMinute : MAX_REQUESTS_PER_MINUTE;
        String bucketKey = isAuthEndpoint ? "auth:" + clientIp : "api:" + clientIp;
        long nowMinute = System.currentTimeMillis() / 60000;

        // FIX SEC-04 + LOW-03: Active lock-free eviction policy for expired windows and hard cap against IP-flood OOM
        long lastCleanup = lastCleanupMinute.get();
        if ((nowMinute > lastCleanup && lastCleanupMinute.compareAndSet(lastCleanup, nowMinute))
                || requestCounts.size() >= MAX_TRACKED_CLIENTS) {
            requestCounts.entrySet().removeIf(entry -> entry.getValue().windowStart < nowMinute);
            evictExcessBucketsIfNeeded(bucketKey);
        }

        RequestCounter counter = requestCounts.compute(bucketKey, (key, existing) -> {
            if (existing == null || existing.windowStart != nowMinute) {
                return new RequestCounter(nowMinute);
            }
            existing.count.incrementAndGet();
            return existing;
        });

        int currentCount = counter.count.get();
        int remaining = Math.max(0, bucketLimit - currentCount);
        long secondsUntilReset = 60 - ((System.currentTimeMillis() / 1000) % 60);

        httpResponse.setHeader("RateLimit-Limit", String.valueOf(bucketLimit));
        httpResponse.setHeader("RateLimit-Remaining", String.valueOf(remaining));
        httpResponse.setHeader("RateLimit-Reset", String.valueOf(secondsUntilReset));

        if (currentCount > bucketLimit) {
            httpResponse.setStatus(429); // 429 Too Many Requests
            httpResponse.setHeader("Retry-After", "60"); // RFC 6585: standard Retry-After is a fixed 60s window restart
            httpResponse.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            httpResponse.setCharacterEncoding("UTF-8");
            String requestId = MDC.get("requestId");
            String requestIdField = (requestId != null && !requestId.isBlank())
                    ? ",\"requestId\":\"" + requestId + "\""
                    : "";
            httpResponse.getWriter().write(
                    "{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,"
                            + "\"detail\":\"Rate limit exceeded. Please retry after 60 seconds.\","
                            + "\"error\":\"Too Many Requests\","
                            + "\"message\":\"Rate limit exceeded. Please retry after 60 seconds.\","
                            + "\"timestamp\":\"" + Instant.now() + "\"" + requestIdField + "}"
            );
            return;
        }

        chain.doFilter(request, response);
    }

    private String getClientIp(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown-ip";
        if (isTrustedProxy(remoteAddr)) {
            String xf = request.getHeader("X-Forwarded-For");
            if (xf != null && !xf.isBlank()) {
                String candidate = xf.split(",")[0].trim();
                if (!candidate.isBlank()) {
                    return candidate;
                }
            }
        }
        return remoteAddr;
    }

    private boolean isTrustedProxy(String ip) {
        return ip != null && trustedProxies.contains(ip.toLowerCase());
    }

    private void evictExcessBucketsIfNeeded(String activeClientIp) {
        if (requestCounts.size() < MAX_TRACKED_CLIENTS || requestCounts.containsKey(activeClientIp)) {
            return;
        }
        int toRemove = requestCounts.size() - MAX_TRACKED_CLIENTS + 1;
        var it = requestCounts.keySet().iterator();
        while (it.hasNext() && toRemove > 0) {
            String key = it.next();
            if (!key.equals(activeClientIp)) {
                it.remove();
                toRemove--;
            }
        }
    }
}

