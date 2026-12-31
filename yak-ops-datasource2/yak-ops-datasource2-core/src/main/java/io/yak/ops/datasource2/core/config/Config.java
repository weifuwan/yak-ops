/*
 * Adapted from Apache Gravitino Config.java (8975bbaf).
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
 * Modified for Yak-Ops: datasource configuration management.
 */

package io.yak.ops.datasource2.core.config;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * 配置管理抽象类。
 *
 * <p>负责管理当前实例的配置数据，
 * 提供统一的配置加载、读取和写入能力。
 */
public abstract class Config {

    private static final Logger LOG =
            Logger.getLogger(Config.class.getName());

    /**
     * 当前实例的配置集合。
     */
    protected final ConcurrentMap<String, String> configMap =
            new ConcurrentHashMap<>();

    /**
     * 创建一个空的配置实例。
     */
    protected Config() {
    }

    /**
     * 从 Map 中加载配置。
     *
     * <p>仅加载满足过滤条件的配置项。
     * 已存在的同名配置将被覆盖。
     *
     * @param properties 配置集合
     * @param filter 配置键过滤条件
     */
    public void loadFromMap(
            Map<String, String> properties,
            Predicate<String> filter) {

        Objects.requireNonNull(properties, "properties");
        Objects.requireNonNull(filter, "filter");

        properties.forEach((key, value) -> {

            String name = Objects.requireNonNull(
                    key, "配置键不能为 null").trim();

            if (!name.isEmpty() && filter.test(name)) {

                configMap.put(
                        name,
                        Objects.requireNonNull(
                                value,
                                "配置值不能为 null，键为 " + name));
            }
        });
    }

    /**
     * 根据配置项定义读取配置值。
     *
     * @param entry 配置项定义
     * @param <T> 配置值类型
     * @return 转换后的配置值
     */
    public <T> T get(ConfigEntry<T> entry) {
        return entry.readFrom(configMap);
    }

    /**
     * 根据配置项定义写入配置值。
     *
     * @param entry 配置项定义
     * @param value 配置值
     * @param <T> 配置值类型
     */
    public <T> void set(ConfigEntry<T> entry, T value) {

        if (entry.isDeprecated()) {
            LOG.warning("配置项已废弃，键为 " + entry.getKey());
        }

        if (value == null) {
            LOG.warning("忽略空值，键为 " + entry.getKey());
            return;
        }

        entry.writeTo(configMap, value);
    }

    /**
     * 获取原始字符串配置值。
     *
     * <p>不执行类型转换、默认值处理和配置校验。
     *
     * @param key 配置键
     * @return 原始配置值，不存在时返回 null
     */
    public String getRawString(String key) {
        return configMap.get(key);
    }

    /**
     * 获取原始字符串配置值。
     *
     * @param key 配置键
     * @param defaultValue 默认值
     * @return 原始配置值或指定的默认值
     */
    public String getRawString(
            String key,
            String defaultValue) {

        return configMap.getOrDefault(key, defaultValue);
    }

    /**
     * 获取指定前缀的配置集合。
     *
     * <p>返回结果中的配置键将移除指定前缀。
     *
     * @param prefix 配置前缀
     * @return 不可修改的配置集合
     */
    public Map<String, String> getConfigsWithPrefix(
            String prefix) {

        Objects.requireNonNull(prefix, "prefix");

        Map<String, String> result = new HashMap<>();

        configMap.forEach((key, value) -> {

            if (key.startsWith(prefix)) {
                result.put(
                        key.substring(prefix.length()),
                        value);
            }
        });

        return Collections.unmodifiableMap(result);
    }

    /**
     * 获取当前实例的全部原始配置。
     *
     * @return 不可修改的配置视图
     */
    public Map<String, String> getAllConfig() {
        return Collections.unmodifiableMap(configMap);
    }
}