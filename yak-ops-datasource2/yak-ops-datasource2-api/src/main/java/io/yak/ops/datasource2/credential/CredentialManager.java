package io.yak.ops.datasource2.credential;

/** Resolve a reference in the source's project. The caller must clear the returned buffer. */
public interface CredentialManager {

    char[] resolve(long projectCode, long dataSourceId, String reference);
}
