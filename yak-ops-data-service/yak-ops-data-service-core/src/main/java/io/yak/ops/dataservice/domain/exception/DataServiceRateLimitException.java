package io.yak.ops.dataservice.domain.exception;

/** Shared per-key minute window quota was exceeded. */
public class DataServiceRateLimitException extends RuntimeException {

    private final Long apiKeyId;
    private final String apiKeyName;
    private final String apiKeyPrefix;

    public DataServiceRateLimitException(String message, Long apiKeyId, String apiKeyName, String apiKeyPrefix) {
        super(message);
        this.apiKeyId = apiKeyId;
        this.apiKeyName = apiKeyName;
        this.apiKeyPrefix = apiKeyPrefix;
    }

    public Long getApiKeyId() {
        return apiKeyId;
    }

    public String getApiKeyName() {
        return apiKeyName;
    }

    public String getApiKeyPrefix() {
        return apiKeyPrefix;
    }
}