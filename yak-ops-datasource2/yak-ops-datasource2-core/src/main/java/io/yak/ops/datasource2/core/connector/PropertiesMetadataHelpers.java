/*
 * Adapted from Apache Gravitino PropertiesMetadataHelpers.java.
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
 * Modified for Yak-Ops: datasource property validation.
 */

package io.yak.ops.datasource2.core.connector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 属性元数据辅助工具类。
 *
 * <p>根据属性元数据定义，对用户提交的属性集合执行通用校验。
 */
public final class PropertiesMetadataHelpers {

    private PropertiesMetadataHelpers() {
    }

    /**
     * 校验属性值的格式。
     *
     * <p>通过属性定义提供的解码器，
     * 判断原始字符串能否转换为目标类型。
     *
     * @param key 属性名称
     * @param value 属性值
     * @param decoder 属性解码器
     * @param <T> 属性值类型
     * @return 解码后的属性值
     */
    public static <T> T checkValueFormat(
            String key,
            String value,
            Function<String, T> decoder) {

        try {

            return decoder.apply(value);

        } catch (IllegalArgumentException ex) {

            // 避免异常信息泄露密码等敏感配置值
            throw new IllegalArgumentException(
                    "属性格式错误 " + key);
        }
    }

    /**
     * 校验创建数据源时提交的属性集合。
     *
     * @param metadata 属性元数据
     * @param properties 用户提交的属性集合
     */
    public static void validatePropertyForCreate(
            PropertiesMetadata metadata,
            Map<String, String> properties) {

        Map<String, String> values =
                properties == null
                        ? Collections.emptyMap()
                        : properties;

        // 1. 检查属性名、空值以及系统保留属性
        for (Map.Entry<String, String> item : values.entrySet()) {

            String key = item.getKey();

            if (key == null
                    || key.isEmpty()
                    || !key.equals(key.trim())) {

                throw new IllegalArgumentException(
                        "属性名不能为空或包含首尾空格");
            }

            if (item.getValue() == null) {
                throw new IllegalArgumentException(
                        "属性值不能为 null，属性名为 " + key);
            }

            if (metadata.isReservedProperty(key)) {
                throw new IllegalArgumentException(
                        "禁止设置系统保留属性 " + key);
            }
        }

        // 2. 检查必填属性是否缺失
        List<String> missing = new ArrayList<>();

        for (PropertyEntry<?> entry :
                metadata.propertyEntries().values()) {

            if (!entry.isRequired()) {
                continue;
            }

            String name = entry.getName();

            boolean present = entry.isPrefix()
                    ? values.keySet()
                    .stream()
                    .anyMatch(k -> k.startsWith(name))
                    : values.containsKey(name);

            if (!present) {
                missing.add(name);
            }
        }

        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(
                    "缺少必填属性 " + missing);
        }

        // 3. 检查已定义属性的值格式
        values.forEach((key, value) -> {

            if (metadata.containsProperty(key)) {

                checkValueFormat(
                        key,
                        value,
                        metadata.getPropertyEntry(key)::decode
                );
            }
        });
    }
}