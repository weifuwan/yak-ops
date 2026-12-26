package io.yak.ops.api.filter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Serves the React application for browser navigations to client-side routes.
 *
 * <p>API requests are left untouched: browser navigations advertise text/html, while the
 * frontend's fetch requests use a wildcard or application/json Accept header. This is
 * important for paths such as /resources that exist in both the UI router and API.</p>
 */
public class SpaFallbackFilter extends OncePerRequestFilter {

    private static final List<String> SPA_ROUTE_PREFIXES = Arrays.asList(
            "/login",
            "/overview",
            "/data-development",
            "/data-agent",
            "/kimball",
            "/resources",
            "/data-source",
            "/data-sync",
            "/data-quality",
            "/data-service",
            "/operations",
            "/management");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String accept = request.getHeader("Accept");
        if (accept == null || !accept.toLowerCase(Locale.ROOT).contains("text/html")) {
            return true;
        }

        String requestUri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = requestUri.substring(contextPath.length());
        if (path.isEmpty() || "/".equals(path)) {
            return true;
        }

        // These are backend authentication endpoints, not React routes.
        if ("/login/sso".equals(path) || path.startsWith("/login/oauth2/")) {
            return true;
        }

        for (String routePrefix : SPA_ROUTE_PREFIXES) {
            if (routePrefix.equals(path) || path.startsWith(routePrefix + "/")) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        request.getRequestDispatcher("/index.html").forward(request, response);
    }
}
