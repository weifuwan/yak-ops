package io.yak.ops.dataservice.support;

import org.apache.commons.lang3.StringUtils;

public final class DataServicePaths {

    private DataServicePaths() {
    }

    public static String normalizePath(String path) {
        if (StringUtils.isBlank(path)) {
            throw new IllegalArgumentException("服务路径不能为空");
        }
        String value = path.trim();
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        value = value.replaceAll("/{2,}", "/");
        if (value.length() > 1 && value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.length() > 255) {
            throw new IllegalArgumentException("服务路径不能超过 255 个字符");
        }
        if (!value.matches("/[A-Za-z0-9._~/-]+")) {
            throw new IllegalArgumentException("服务路径仅支持字母、数字、-、_、. 和 /：" + value);
        }
        return value;
    }

    public static String runtimePath(String path) {
        return "/api/v1/data-service/runtime" + path;
    }
}