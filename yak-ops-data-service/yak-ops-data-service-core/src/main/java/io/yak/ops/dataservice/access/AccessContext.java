package io.yak.ops.dataservice.access;

import lombok.Data;

@Data
public class AccessContext {

    private String callerType;

    private Long apiKeyId;

    private String apiKeyName;

    private String apiKeyPrefix;

    private Long consumerId;

    public AccessContext(String callerType, Long apiKeyId, String apiKeyName,
                         String apiKeyPrefix, Long consumerId) {
        this.callerType = callerType;
        this.apiKeyId = apiKeyId;
        this.apiKeyName = apiKeyName;
        this.apiKeyPrefix = apiKeyPrefix;
        this.consumerId = consumerId;
    }

    public static AccessContext publicAccess() {
        return new AccessContext("PUBLIC", null, null, null, null);
    }

    public static AccessContext console() {
        return new AccessContext("CONSOLE", null, null, null, null);
    }

    public static AccessContext rejectedApiKey() {
        return new AccessContext("API_KEY", null, null, null, null);
    }
}
