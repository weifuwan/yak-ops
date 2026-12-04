package io.yak.ops.plugin.task.datasync.flink;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Shared HTTP boundary for the public Flink REST API. */
public final class FlinkRestClient {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int MAX_ERROR_BODY_LENGTH = 2_048;

    private final HttpClient httpClient;

    public FlinkRestClient() {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    }

    public FlinkRestClient(HttpClient httpClient) {
        this.httpClient = httpClient;
    }

    public JsonNode getJson(String url, Duration timeout) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException(
                    "Flink REST returned HTTP " + response.statusCode()
                            + " for " + url
                            + "; response body: " + truncateResponseBody(response.body()));
        }
        return OBJECT_MAPPER.readTree(response.body());
    }

    public static String normalizeBaseUrl(String endpoint) {
        if (endpoint == null || endpoint.trim().isEmpty()) {
            throw new IllegalArgumentException("Flink REST endpoint is required");
        }
        return endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
    }

    private static String truncateResponseBody(String body) {
        String normalized = body == null ? "" : body.replaceAll("\\s+", " ").trim();
        if (normalized.isEmpty()) {
            return "<empty>";
        }
        if (normalized.length() > MAX_ERROR_BODY_LENGTH) {
            return normalized.substring(0, MAX_ERROR_BODY_LENGTH) + "...";
        }
        return normalized;
    }
}
