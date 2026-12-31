/*
 * Adapted from Apache Gravitino ConfigBuilder.java (8975bbaf).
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
 * Modified for Yak-Ops: package, documentation and shared conversion logic.
 */

package io.yak.ops.datasource2.core.config;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * 配置项构建器。
 *
 * <p>用于构建不同数据类型的 ConfigEntry，
 * 统一管理配置项的基本信息及类型转换规则。
 */
public class ConfigBuilder {

    /**
     * 配置项唯一标识。
     */
    private final String key;

    /**
     * 配置项别名，用于兼容历史配置。
     */
    private List<String> alternatives = Collections.emptyList();

    /**
     * 配置项描述。
     */
    private String doc = "";

    /**
     * 引入该配置项的版本。
     */
    private String version = "0.1.0";

    /**
     * 是否为公开配置。
     */
    private boolean isPublic = true;

    /**
     * 是否已废弃。
     */
    private boolean isDeprecated;

    /**
     * 创建配置项构建器。
     *
     * @param key 配置项唯一标识
     */
    public ConfigBuilder(String key) {
        this.key = key;
    }

    /**
     * 设置配置项别名。
     *
     * @param alternatives 配置项别名集合
     * @return 当前构建器
     */
    public ConfigBuilder alternatives(List<String> alternatives) {
        this.alternatives = alternatives;
        return this;
    }

    /**
     * 设置配置项描述。
     *
     * @param doc 配置项描述
     * @return 当前构建器
     */
    public ConfigBuilder doc(String doc) {
        this.doc = doc;
        return this;
    }

    /**
     * 设置引入该配置项的版本。
     *
     * @param version 版本号
     * @return 当前构建器
     */
    public ConfigBuilder version(String version) {
        this.version = version;
        return this;
    }

    /**
     * 将配置项标记为内部配置。
     *
     * @return 当前构建器
     */
    public ConfigBuilder internal() {
        this.isPublic = false;
        return this;
    }

    /**
     * 将配置项标记为已废弃。
     *
     * @return 当前构建器
     */
    public ConfigBuilder deprecated() {
        this.isDeprecated = true;
        return this;
    }

    /**
     * 构建 String 类型的配置项。
     *
     * <p>保留原始字符串，包括首尾空格。
     *
     * @return String 类型配置项
     */
    public ConfigEntry<String> stringConf() {

        ConfigEntry<String> entry = newEntry();

        entry.setValueConverter(Function.identity());
        entry.setStringConverter(Function.identity());

        return entry;
    }

    /**
     * 构建 Integer 类型的配置项。
     *
     * @return Integer 类型配置项
     */
    public ConfigEntry<Integer> intConf() {
        return typedConf(Integer::parseInt);
    }

    /**
     * 构建 Long 类型的配置项。
     *
     * @return Long 类型配置项
     */
    public ConfigEntry<Long> longConf() {
        return typedConf(Long::parseLong);
    }

    /**
     * 构建 Double 类型的配置项。
     *
     * @return Double 类型配置项
     */
    public ConfigEntry<Double> doubleConf() {
        return typedConf(Double::parseDouble);
    }

    /**
     * 构建 Boolean 类型的配置项。
     *
     * @return Boolean 类型配置项
     */
    public ConfigEntry<Boolean> booleanConf() {
        return typedConf(Boolean::parseBoolean);
    }

    /**
     * 根据当前构建器中的基本信息创建配置项。
     *
     * @param <T> 配置值类型
     * @return 配置项
     */
    private <T> ConfigEntry<T> newEntry() {

        return new ConfigEntry<>(
                key,
                version,
                doc,
                alternatives,
                isPublic,
                isDeprecated);
    }

    /**
     * 构建指定类型的配置项。
     *
     * <p>统一处理数值类型及布尔类型的空值、
     * 首尾空格、类型转换和字符串转换。
     *
     * @param parser 字符串解析器
     * @param <T> 配置值类型
     * @return 指定类型的配置项
     */
    private <T> ConfigEntry<T> typedConf(
            Function<String, T> parser) {

        ConfigEntry<T> entry = newEntry();

        // String -> T
        entry.setValueConverter(raw -> {

            if (raw == null || raw.trim().isEmpty()) {
                return null;
            }

            return parser.apply(raw.trim());
        });

        // T -> String
        entry.setStringConverter(value ->
                value == null ? null : String.valueOf(value));

        return entry;
    }
}