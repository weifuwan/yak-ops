/*
 * Adapted from Apache Gravitino JdbcConfig.java (8975bbaf).
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * Modified for Yak-Ops: configuration definitions and validation.
 */

package io.yak.ops.datasource2.provider.jdbc.config;

import io.yak.ops.datasource2.core.config.Config;
import io.yak.ops.datasource2.core.config.ConfigBuilder;
import io.yak.ops.datasource2.core.config.ConfigEntry;

import java.util.Map;
import java.util.Objects;

/**
 * JDBC 数据源公共配置。
 *
 * <p>统一定义 JDBC 数据源的连接参数、
 * 连接池参数以及连接验证参数。
 */
public class JdbcConfig extends Config {

    /**
     * JDBC 连接地址。
     */
    public static final ConfigEntry<String> JDBC_URL =
            requiredText("jdbc-url", "JDBC 连接地址");

    /**
     * JDBC 驱动类名。
     */
    public static final ConfigEntry<String> JDBC_DRIVER =
            requiredText("jdbc-driver", "JDBC 驱动类名");

    /**
     * 数据库名称。
     *
     * <p>不同 JDBC 数据源可以根据自身需求决定是否提供。
     */
    public static final ConfigEntry<String> JDBC_DATABASE =
            option("jdbc-database", "数据库名称")
                    .stringConf()
                    .checkValue(
                            v -> v == null || !v.trim().isEmpty(),
                            "数据库名称不能是空白字符串")
                    .create();

    /**
     * 数据库用户名。
     */
    public static final ConfigEntry<String> USERNAME =
            requiredText("jdbc-user", "数据库用户名");

    /**
     * 数据库密码。
     *
     * <p>允许空字符串，不允许 null。
     */
    public static final ConfigEntry<String> PASSWORD =
            option("jdbc-password", "数据库密码")
                    .stringConf()
                    .checkValue(
                            Objects::nonNull,
                            "密码不能为 null")
                    .create();

    /**
     * 连接池最小连接数。
     */
    public static final ConfigEntry<Integer> POOL_MIN_SIZE =
            positiveInt(
                    "jdbc.pool.min-size",
                    "最小连接数",
                    2);

    /**
     * 连接池最大连接数。
     */
    public static final ConfigEntry<Integer> POOL_MAX_SIZE =
            positiveInt(
                    "jdbc.pool.max-size",
                    "最大连接数",
                    10);

    /**
     * 连接池最大空闲连接数。
     */
    public static final ConfigEntry<Integer> POOL_MAX_IDLE =
            positiveInt(
                    "jdbc.pool.max-idle",
                    "最大空闲连接数",
                    8);

    /**
     * 从连接池借出连接时是否检测连接有效性。
     */
    public static final ConfigEntry<Boolean> TEST_ON_BORROW =
            option(
                    "jdbc.pool.test-on-borrow",
                    "借出连接时是否检查可用性")
                    .booleanConf()
                    .createWithDefault(true);

    /**
     * 从连接池获取连接的最大等待时间，单位为毫秒。
     */
    public static final ConfigEntry<Long> POOL_MAX_WAIT_MS =
            option(
                    "jdbc.pool.max-wait-ms",
                    "获取连接的最长等待时间（毫秒）")
                    .longConf()
                    .checkValue(
                            v -> v > 0,
                            "等待时间必须大于 0")
                    .createWithDefault(30_000L);

    /**
     * JDBC 连接超时时间，单位为毫秒。
     */
    public static final ConfigEntry<Long> CONNECT_TIMEOUT_MS =
            option(
                    "jdbc.pool.connect-timeout-ms",
                    "连接超时时间（毫秒）")
                    .longConf()
                    .checkValue(
                            v -> v > 0 && v <= Integer.MAX_VALUE,
                            "连接超时时间必须在 1 到 2147483647 毫秒之间")
                    .createWithDefault(30_000L);

    /**
     * 创建数据源时是否验证连接。
     */
    public static final ConfigEntry<Boolean> VERIFY_ON_CREATE =
            option(
                    "verify-on-create",
                    "创建数据源时是否验证连接")
                    .booleanConf()
                    .createWithDefault(true);

    /**
     * 创建 JDBC 配置实例。
     *
     * @param properties 数据源实际配置
     */
    public JdbcConfig(Map<String, String> properties) {
        loadFromMap(properties, key -> true);
    }

    /**
     * 获取 JDBC 连接地址。
     */
    public String getJdbcUrl() {
        return get(JDBC_URL);
    }

    /**
     * 获取 JDBC 驱动类名。
     */
    public String getJdbcDriver() {
        return get(JDBC_DRIVER);
    }

    /**
     * 获取数据库名称。
     */
    public String getJdbcDatabase() {
        return get(JDBC_DATABASE);
    }

    /**
     * 获取数据库用户名。
     */
    public String getUsername() {
        return get(USERNAME);
    }

    /**
     * 获取数据库密码。
     */
    public String getPassword() {
        return get(PASSWORD);
    }

    /**
     * 获取最小连接数。
     */
    public int getPoolMinSize() {
        return get(POOL_MIN_SIZE);
    }

    /**
     * 获取最大连接数。
     */
    public int getPoolMaxSize() {
        return get(POOL_MAX_SIZE);
    }

    /**
     * 获取最大空闲连接数。
     *
     * <p>最大空闲连接数不能超过最大连接数。
     */
    public int getPoolMaxIdle() {
        return Math.min(
                get(POOL_MAX_IDLE),
                getPoolMaxSize());
    }

    /**
     * 获取借出连接时是否检查有效性。
     */
    public boolean getTestOnBorrow() {
        return strictBoolean(TEST_ON_BORROW);
    }

    /**
     * 获取最大等待时间。
     */
    public long getMaxWaitMs() {
        return get(POOL_MAX_WAIT_MS);
    }

    /**
     * 获取连接超时时间。
     */
    public long getConnectTimeoutMs() {
        return get(CONNECT_TIMEOUT_MS);
    }

    /**
     * 获取创建数据源时是否验证连接。
     */
    public boolean getVerifyOnCreate() {
        return strictBoolean(VERIFY_ON_CREATE);
    }

    /**
     * 创建 JDBC 配置项构建器。
     */
    private static ConfigBuilder option(
            String key,
            String doc) {

        return new ConfigBuilder(key)
                .doc(doc)
                .version("2.1.0");
    }

    /**
     * 构建不能为空的字符串配置项。
     */
    private static ConfigEntry<String> requiredText(
            String key,
            String doc) {

        return option(key, doc)
                .stringConf()
                .checkValue(
                        v -> v != null && !v.trim().isEmpty(),
                        "不能为空")
                .create();
    }

    /**
     * 构建必须大于零的整数配置项。
     */
    private static ConfigEntry<Integer> positiveInt(
            String key,
            String doc,
            int defaultValue) {

        return option(key, doc)
                .intConf()
                .checkValue(
                        v -> v > 0,
                        "必须大于 0")
                .createWithDefault(defaultValue);
    }

    /**
     * 严格读取布尔类型配置。
     *
     * <p>避免 Boolean.parseBoolean() 将非法字符串
     * 静默转换为 false。
     */
    private boolean strictBoolean(ConfigEntry<Boolean> entry) {

        String raw = getRawString(entry.getKey());

        if (raw == null) {
            return entry.getDefaultValue();
        }

        String value = raw.trim();

        if ("true".equalsIgnoreCase(value)) {
            return true;
        }

        if ("false".equalsIgnoreCase(value)) {
            return false;
        }

        throw new IllegalArgumentException(
                entry.getKey() + " 只能是 true 或 false");
    }
}