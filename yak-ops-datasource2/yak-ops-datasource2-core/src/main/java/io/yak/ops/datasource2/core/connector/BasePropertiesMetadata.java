/*
 * Adapted from Apache Gravitino BasePropertiesMetadata.java (8975bbaf).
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
 * Modified for Yak-Ops: shared properties and collection handling.
 */

package io.yak.ops.datasource2.core.connector;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 属性元数据基础抽象类。
 *
 * <p>负责公共属性合并、属性重复检查、
 * 属性集合初始化及缓存管理。
 *
 * <p>具体实现类通过 specificPropertyEntries()
 * 提供自身特有的属性定义。
 */
public abstract class BasePropertiesMetadata
        implements PropertiesMetadata {

    /**
     * 所有数据源共享的基础属性定义。
     */
    protected static final Map<String, PropertyEntry<?>>
            BASIC_PROPERTY_ENTRIES = Collections.emptyMap();

    /**
     * 初始化完成的属性元数据集合。
     */
    private volatile Map<String, PropertyEntry<?>> propertyEntries;

    /**
     * 获取全部属性定义。
     *
     * <p>采用双重检查锁实现延迟初始化。
     *
     * @return 不可修改的属性定义集合
     */
    @Override
    public Map<String, PropertyEntry<?>> propertyEntries() {

        Map<String, PropertyEntry<?>> result = propertyEntries;

        if (result == null) {

            synchronized (this) {

                result = propertyEntries;

                if (result == null) {

                    result = buildBasePropertyEntries();

                    propertyEntries = result;
                }
            }
        }

        return result;
    }

    /**
     * 构建基础属性元数据集合。
     *
     * <p>合并具体实现类的特有属性与平台公共属性，
     * 并检查属性名称是否存在冲突。
     *
     * @return 不可修改的属性定义集合
     */
    protected final Map<String, PropertyEntry<?>>
    buildBasePropertyEntries() {

        Map<String, PropertyEntry<?>> result =
                new LinkedHashMap<>();

        // 1. 加载子类特有属性
        specificPropertyEntries().forEach((name, entry) -> {

            // 保证 Map 的 key 与属性定义中的名称一致
            if (!entry.getName().equals(name)) {
                throw new IllegalArgumentException(
                        "属性键与定义名称不一致，键为 " + name);
            }

            result.put(name, entry);
        });

        // 2. 合并平台公共属性
        BASIC_PROPERTY_ENTRIES.values()
                .forEach(entry -> putUnique(result, entry));

        // 3. 返回不可修改的属性集合
        return Collections.unmodifiableMap(result);
    }

    /**
     * 根据属性名称构建属性索引。
     *
     * <p>用于简化子类构建属性集合的过程，
     * 同时避免同名属性被静默覆盖。
     *
     * @param entries 属性定义集合
     * @return 不可修改的属性索引
     */
    protected static Map<String, PropertyEntry<?>> indexByName(
            PropertyEntry<?>... entries) {

        Map<String, PropertyEntry<?>> result =
                new LinkedHashMap<>();

        for (PropertyEntry<?> entry : entries) {
            putUnique(result, entry);
        }

        return Collections.unmodifiableMap(result);
    }

    /**
     * 添加属性定义并检查名称是否重复。
     *
     * @param target 目标属性集合
     * @param entry 属性定义
     */
    private static void putUnique(
            Map<String, PropertyEntry<?>> target,
            PropertyEntry<?> entry) {

        String name = entry.getName();

        if (target.putIfAbsent(name, entry) != null) {
            throw new IllegalArgumentException(
                    "属性重复定义，属性名为 " + name);
        }
    }

    /**
     * 获取具体实现类特有的属性定义。
     *
     * @return 特有属性定义集合
     */
    protected abstract Map<String, PropertyEntry<?>>
    specificPropertyEntries();
}