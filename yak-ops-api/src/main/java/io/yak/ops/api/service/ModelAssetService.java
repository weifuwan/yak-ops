package io.yak.ops.api.service;

import io.yak.ops.dao.entity.User;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public interface ModelAssetService {

    Map<String, Boolean> access(User user, long projectCode);

    <T> T write(ModelAsset type, String id, Supplier<T> change);

    <T> T writeTables(List<String> ids, Supplier<T> change);

    void requireCurrentVersion(String id, Integer versionNumber);

    Map<String, Object> compare(ModelAsset type, String id, Integer number);
}
