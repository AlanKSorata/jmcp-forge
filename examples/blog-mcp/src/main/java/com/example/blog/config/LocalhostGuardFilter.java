package com.example.blog.config;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.util.Set;

/**
 * DNS-rebinding 防护（MCP 传输安全要求，官方 conformance dns-rebinding-protection 场景）：
 * 校验 Host / Origin 头，非本机地址一律 403。
 * 本机地址：localhost、127.0.0.1、[::1]（可带端口）。
 */
@Component
public class LocalhostGuardFilter implements Filter {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]", "::1");

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        String origin = req.getHeader("Origin");
        if (origin != null && !origin.isBlank()) {
            String host = origin.startsWith("http") ? URI.create(origin).getHost() : origin;
            if (host == null || !LOCAL_HOSTS.contains(host)) {
                reject(response);
                return;
            }
        }
        String host = req.getHeader("Host");
        if (host != null && !isLocalWithPort(host)) {
            reject(response);
            return;
        }
        chain.doFilter(request, response);
    }

    /** Host 头形如 127.0.0.1:8080 / [::1]:8080，剥离端口后比对 */
    private boolean isLocalWithPort(String hostHeader) {
        String noPort = hostHeader;
        if (hostHeader.startsWith("[")) {
            int close = hostHeader.indexOf(']');
            if (close >= 0) {
                noPort = hostHeader.substring(0, close + 1);
            }
        } else {
            int colon = hostHeader.lastIndexOf(':');
            if (colon >= 0) {
                noPort = hostHeader.substring(0, colon);
            }
        }
        return LOCAL_HOSTS.contains(noPort);
    }

    private void reject(ServletResponse response) throws IOException {
        HttpServletResponse res = (HttpServletResponse) response;
        res.setStatus(HttpServletResponse.SC_FORBIDDEN);
        res.setContentType("application/json");
        res.getWriter().write("{\"error\":\"forbidden\",\"reason\":\"non-local host/origin\"}");
    }
}
