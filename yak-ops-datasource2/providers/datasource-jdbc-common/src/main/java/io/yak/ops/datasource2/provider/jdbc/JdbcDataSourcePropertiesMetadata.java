package io.yak.ops.datasource2.provider.jdbc;

/*
 * Adapted from Apache Gravitino JdbcCatalogPropertiesMetadata.java.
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
 * Modified for Yak-Ops: datasource properties metadata.
 */


import io.yak.ops.datasource2.core.config.ConfigEntry;
import io.yak.ops.datasource2.core.connector.BasePropertiesMetadata;
import io.yak.ops.datasource2.core.connector.PropertyEntry;
import io.yak.ops.datasource2.provider.jdbc.config.JdbcConfig;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * JDBC 数据源属性元数据。
 *
 * <p>统一定义 JDBC 数据源支持的属性及其管理规则，
 * 包括必填属性、隐藏属性、默认值以及属性类型。
 */
public class JdbcDataSourcePropertiesMetadata
        extends BasePropertiesMetadata {

    /**
     * JDBC 数据源公共属性定义。
     */
    private static final Map<String, PropertyEntry<?>>
            PROPERTIES_METADATA = indexByName(

            // JDBC 连接地址
            text(JdbcConfig.JDBC_URL)
                    .withRequired(true)
                    .build(),

            // 数据库名称
            text(JdbcConfig.JDBC_DATABASE)
                    .build(),

            // JDBC 驱动类名
            text(JdbcConfig.JDBC_DRIVER)
                    .withRequired(true)
                    .build(),

            // 数据库用户名
            text(JdbcConfig.USERNAME)
                    .withRequired(true)
                    .build(),

            // 数据库密码
            text(JdbcConfig.PASSWORD)
                    .withRequired(true)
                    .withHidden(true)
                    .build(),

            // 最小连接数
            number(
                    JdbcConfig.POOL_MIN_SIZE,
                    Integer.class,
                    Integer::valueOf),

            // 最大连接数
            number(
                    JdbcConfig.POOL_MAX_SIZE,
                    Integer.class,
                    Integer::valueOf),

            // 最大空闲连接数
            number(
                    JdbcConfig.POOL_MAX_IDLE,
                    Integer.class,
                    Integer::valueOf),

            // 获取连接最大等待时间
            number(
                    JdbcConfig.POOL_MAX_WAIT_MS,
                    Long.class,
                    Long::valueOf),

            // 借出连接时检测
            flag(JdbcConfig.TEST_ON_BORROW),

            // 连接超时时间
            number(
                    JdbcConfig.CONNECT_TIMEOUT_MS,
                    Long.class,
                    Long::valueOf),

            // 创建时验证连接
            flag(JdbcConfig.VERIFY_ON_CREATE)
    );

    /**
     * 获取 JDBC 特有的属性定义。
     */
    @Override
    protected Map<String, PropertyEntry<?>>
    specificPropertyEntries() {

        return PROPERTIES_METADATA;
    }

    /**
     * 提取 JDBC 数据源支持的配置项。
     *
     * <p>过滤不属于 JDBC 配置定义的属性，
     * 保留原始属性名称及属性值。
     *
     * @param properties 原始属性集合
     * @return JDBC 配置集合
     */
    public Map<String, String> transformProperties(
            Map<String, String> properties) {

        Map<String, String> result = new LinkedHashMap<>();

        properties.forEach((key, value) -> {

            if (PROPERTIES_METADATA.containsKey(key)) {
                result.put(key, value);
            }
        });

        return result;
    }

    /**
     * 根据 ConfigEntry 创建基础属性构建器。
     *
     * <p>复用配置项的名称、描述、默认值。
     */
    private static <T> PropertyEntry.Builder<T> base(
            ConfigEntry<T> config,
            Class<T> type) {

        return new PropertyEntry.Builder<T>()
                .withName(config.getKey())
                .withDescription(config.getDoc())
                .withJavaType(type)
                .withDefaultValue(config.getDefaultValue());
    }

    /**
     * 构建字符串属性。
     */
    private static PropertyEntry.Builder<String> text(
            ConfigEntry<String> config) {

        return base(config, String.class)
                .withDecoder(Function.identity())
                .withEncoder(Function.identity());
    }

    /**
     * 构建数值类型属性。
     */
    private static <T extends Number> PropertyEntry<T> number(
            ConfigEntry<T> config,
            Class<T> type,
            Function<String, T> parser) {

        return base(config, type)
                .withDecoder(raw -> raw.trim().isEmpty()
                        ? config.getDefaultValue()
                        : parser.apply(raw.trim()))
                .withEncoder(String::valueOf)
                .build();
    }

    /**
     * 构建布尔类型属性。
     */
    private static PropertyEntry<Boolean> flag(
            ConfigEntry<Boolean> config) {

        return base(config, Boolean.class)
                .withDecoder(raw -> {

                    String value = raw.trim();

                    if ("true".equalsIgnoreCase(value)) {
                        return true;
                    }

                    if ("false".equalsIgnoreCase(value)) {
                        return false;
                    }

                    throw new IllegalArgumentException(
                            config.getKey() + " 只能是 true 或 false");
                })
                .withEncoder(value -> value ? "TRUE" : "FALSE")
                .build();
    }
}
