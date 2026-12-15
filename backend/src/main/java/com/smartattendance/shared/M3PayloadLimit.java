package com.smartattendance.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
@Profile("!dev-stub")
public class M3PayloadLimit extends OncePerRequestFilter {
    private static final int MAX_BYTES = 65_536;
    private static final Set<String> PATHS = Set.of("/api/v1/biometrics/enroll",
            "/api/v1/attendance/check-in", "/api/v1/attendance/check-out", "/api/v1/attendance/temp-in",
            "/api/v1/attendance/temp-out", "/api/v1/attendance/heartbeat", "/api/v1/attendance/break/start",
            "/api/v1/attendance/break/end", "/api/v1/attendance/corrections",
            "/api/v1/payroll/runs", "/api/v1/payroll/runs/preview");

    private final com.fasterxml.jackson.databind.ObjectWriter json;

    public M3PayloadLimit(ObjectMapper json) {
        this.json = json.writer();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path.isEmpty()) path=request.getRequestURI().substring(request.getContextPath().length());
        if ("PUT".equals(request.getMethod())) return !path.matches("/api/v1/payroll/policies/[^/]+");
        return !"POST".equals(request.getMethod()) || !(PATHS.contains(path)
                || path.startsWith("/api/v1/attendance/corrections/") && path.endsWith("/supplement"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request.getContentLengthLong() > MAX_BYTES) {
            reject(response);
            return;
        }
        byte[] contents = request.getInputStream().readNBytes(MAX_BYTES + 1);
        try {
            if (contents.length > MAX_BYTES) {
                reject(response);
                return;
            }
            chain.doFilter(new BufferedRequest(request, contents), response);
        } finally {
            Arrays.fill(contents, (byte) 0);
        }
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(),
                ApiEnvelope.fail("PAYLOAD_TOO_LARGE", "Dữ liệu gửi lên vượt giới hạn.", false, Map.of(), "live"));
    }

    private static class BufferedRequest extends HttpServletRequestWrapper {
        private final ByteArrayInputStream bytes;

        BufferedRequest(HttpServletRequest request, byte[] contents) {
            super(request);
            bytes = new ByteArrayInputStream(contents);
        }

        @Override
        public ServletInputStream getInputStream() {
            return new ServletInputStream() {
                @Override public boolean isFinished() { return bytes.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException("Synchronous JSON requests only");
                }
                @Override public int read() { return bytes.read(); }
                @Override public int read(byte[] buffer, int offset, int length) {
                    return bytes.read(buffer, offset, length);
                }
            };
        }
    }
}
