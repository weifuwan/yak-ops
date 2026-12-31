package io.yak.ops.datasource2.credential;

/** Each store call issues a fresh, project-scoped reference. The caller clears the input buffer. */
public interface CredentialStore extends CredentialManager {

    String store(long projectCode, long dataSourceId, String key, char[] value);

    void delete(long projectCode, long dataSourceId, String reference);
}
