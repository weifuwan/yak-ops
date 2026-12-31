/*
 * Adapted from Apache Gravitino PropertiesMetadata.java (8975bbaf).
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
 * Modified for Yak-Ops: package and property lookup logic.
 */

package io.yak.ops.datasource2.core.connector;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;

/**
 * 属性元数据管理接口。
 *
 * <p>负责统一管理属性定义，并提供属性查询、
 * 前缀匹配、默认值获取以及属性管理规则查询能力。
 */
public interface PropertiesMetadata {

    /**
     * 获取当前对象支持的全部属性定义。
     *
     * @return 属性名称与属性定义的映射关系
     */
    Map<String, PropertyEntry<?>> propertyEntries();

    /**
     * 获取精确匹配的非前缀属性定义。
     *
     * @param name 属性名称
     * @return 匹配的属性定义
     */
    default Optional<PropertyEntry<?>> getNonPrefixEntry(
            String name) {

        PropertyEntry<?> entry = propertyEntries().get(name);

        if (entry == null || entry.isPrefix()) {
            return Optional.empty();
        }

        return Optional.of(entry);
    }

    /**
     * 获取前缀匹配的属性定义。
     *
     * <p>当存在多个匹配的前缀时，优先返回最长前缀。
     *
     * @param name 属性名称
     * @return 匹配的前缀属性定义
     */
    default Optional<PropertyEntry<?>> getPropertyPrefixEntry(
            String name) {

        return propertyEntries()
                .entrySet()
                .stream()
                .filter(e -> e.getValue().isPrefix()
                        && name.startsWith(e.getKey()))
                .max(Comparator.comparingInt(
                        e -> e.getKey().length()))
                .map(Map.Entry::getValue);
    }

    /**
     * 判断指定属性是否已定义。
     *
     * @param name 属性名称
     * @return 是否存在对应的属性定义
     */
    default boolean containsProperty(String name) {

        return getNonPrefixEntry(name).isPresent()
                || getPropertyPrefixEntry(name).isPresent();
    }

    /**
     * 获取指定属性的元数据定义。
     *
     * <p>优先精确匹配，其次采用最长前缀匹配。
     *
     * @param name 属性名称
     * @return 属性定义
     * @throws IllegalArgumentException 属性未定义
     */
    default PropertyEntry<?> getPropertyEntry(String name) {

        Optional<PropertyEntry<?>> exact =
                getNonPrefixEntry(name);

        if (exact.isPresent()) {
            return exact.get();
        }

        return getPropertyPrefixEntry(name)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "未定义的属性 " + name));
    }

    /**
     * 判断属性是否必填。
     */
    default boolean isRequiredProperty(String name) {

        return getNonPrefixEntry(name)
                .map(PropertyEntry::isRequired)
                .orElse(false)

                || getPropertyPrefixEntry(name)
                .map(PropertyEntry::isRequired)
                .orElse(false);
    }

    /**
     * 判断属性创建后是否不可修改。
     */
    default boolean isImmutableProperty(String name) {

        return getNonPrefixEntry(name)
                .map(PropertyEntry::isImmutable)
                .orElse(false)

                || getPropertyPrefixEntry(name)
                .map(PropertyEntry::isImmutable)
                .orElse(false);
    }

    /**
     * 判断属性值是否需要隐藏。
     */
    default boolean isHiddenProperty(String name) {

        return getNonPrefixEntry(name)
                .map(PropertyEntry::isHidden)
                .orElse(false)

                || getPropertyPrefixEntry(name)
                .map(PropertyEntry::isHidden)
                .orElse(false);
    }

    /**
     * 判断属性是否为系统保留属性。
     */
    default boolean isReservedProperty(String name) {

        return getNonPrefixEntry(name)
                .map(PropertyEntry::isReserved)
                .orElse(false)

                || getPropertyPrefixEntry(name)
                .map(PropertyEntry::isReserved)
                .orElse(false);
    }

    /**
     * 获取指定属性的默认值。
     *
     * @param name 属性名称
     * @return 属性默认值
     */
    default Object getDefaultValue(String name) {

        return getPropertyEntry(name).getDefaultValue();
    }

    /**
     * 从配置集合中获取指定属性的值。
     *
     * <p>如果属性存在，则进行类型转换。
     * 如果属性不存在，则返回属性定义中的默认值。
     *
     * @param properties 实际配置集合
     * @param name 属性名称
     * @return 转换后的属性值或默认值
     */
    default Object getOrDefault(
            Map<String, String> properties,
            String name) {

        PropertyEntry<?> entry = getPropertyEntry(name);

        if (properties != null
                && properties.containsKey(name)) {

            return entry.decode(properties.get(name));
        }

        return entry.getDefaultValue();
    }
}