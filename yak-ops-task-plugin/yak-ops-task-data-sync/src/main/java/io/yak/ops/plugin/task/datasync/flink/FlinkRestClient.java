package io.yak.ops.plugin.task.datasync.flink;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;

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
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
    }

    public JsonNode getJson(String url, Duration timeout) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        String endpoint = StringUtils.substringBefore(url, "?");
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException(
                    "Flink REST returned HTTP " + response.statusCode()
                            + " for " + endpoint
                            + "; response body: " + truncateResponseBody(response.body()));
        }
        JsonNode body;
        try {
            body = OBJECT_MAPPER.readTree(response.body());
        } catch (IOException exception) {
            throw new IOException("Flink REST returned invalid JSON for " + endpoint, exception);
        }
        if (body == null) {
            throw new IOException("Flink REST returned an empty JSON response for " + endpoint);
        }
        return body;
    }

    public static String normalizeBaseUrl(String endpoint) {
        if (StringUtils.isBlank(endpoint)) {
            throw new IllegalArgumentException("Flink REST endpoint is required");
        }
        return StringUtils.stripEnd(endpoint.trim(), "/");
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
