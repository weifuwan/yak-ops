package io.yak.ops.dataservice.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

class DataServiceAuditSanitizerTest {

    private final DataServiceAuditSanitizer sanitizer = new DataServiceAuditSanitizer();

    @Test
    void masksSecretsAndPersonalIdentifiersBeforeSerialization() {
        Map<String, String> input = new LinkedHashMap<>();
        input.put("password", "secret");
        input.put("tokenValue", "abc");
        input.put("mobile", "13812345678");
        input.put("idCard", "110101199001011234");
        input.put("email", "alice@example.com");
        input.put("normal", "value");
        Map<String, String> output = sanitizer.sanitize(input);
        assertEquals("[REDACTED]", output.get("password"));
        assertEquals("[REDACTED]", output.get("tokenValue"));
        assertEquals("138****5678", output.get("mobile"));
        assertEquals("110101********1234", output.get("idCard"));
        assertEquals("a***@example.com", output.get("email"));
        assertEquals("value", output.get("normal"));
    }
}
