/*
 * Adapted from Apache Gravitino ConfigEntry.java (8975bbaf).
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
 * Modified for Yak-Ops: package, getters, logging and validation messages.
 */

package io.yak.ops.datasource2.core.config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * 配置项定义。
 *
 * <p>用于描述一个配置项的基本信息、类型转换规则、
 * 默认值、校验规则以及配置的读取和写入方式。
 *
 * @param <T> 配置值的数据类型
 */
public class ConfigEntry<T> {

    private static final Logger LOG =
            Logger.getLogger(ConfigEntry.class.getName());

    /**
     * 配置项唯一标识。
     */
    private final String key;

    /**
     * 配置项别名，用于兼容历史配置。
     */
    private final List<String> alternatives;

    /**
     * 默认值。
     */
    private T defaultValue;

    /**
     * 配置值转换器，将 String 转换为目标类型 T。
     */
    private Function<String, T> valueConverter;

    /**
     * 字符串转换器，将目标类型 T 转换为 String。
     */
    private Function<T, String> stringConverter;

    /**
     * 配置项描述。
     */
    private final String doc;

    /**
     * 引入该配置项的版本。
     */
    private final String version;

    /**
     * 是否为公开配置。
     */
    private final boolean isPublic;

    /**
     * 是否已废弃。
     */
    private final boolean isDeprecated;

    /**
     * 是否为 Optional 类型配置。
     */
    private boolean isOptional;

    /**
     * 是否显式声明无默认值。
     */
    private boolean hasNoDefault;

    /**
     * 配置值校验器。
     */
    private Consumer<T> validator;

    /**
     * 创建配置项。
     *
     * <p>采用包级访问权限，由同包下的 ConfigBuilder 负责构建。
     */
    ConfigEntry(
            String key,
            String version,
            String doc,
            List<String> alternatives,
            boolean isPublic,
            boolean isDeprecated) {

        this.key = key;
        this.version = version;
        this.doc = doc;
        this.alternatives = alternatives;
        this.isPublic = isPublic;
        this.isDeprecated = isDeprecated;
    }

    public String getKey() {
        return key;
    }

    public List<String> getAlternatives() {
        return alternatives;
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public String getDoc() {
        return doc;
    }

    public String getVersion() {
        return version;
    }

    public boolean isPublic() {
        return isPublic;
    }

    public boolean isDeprecated() {
        return isDeprecated;
    }

    /**
     * 设置配置值转换器。
     */
    void setValueConverter(Function<String, T> valueConverter) {
        this.valueConverter = valueConverter;
    }

    /**
     * 设置字符串转换器。
     */
    void setStringConverter(Function<T, String> stringConverter) {
        this.stringConverter = stringConverter;
    }

    /**
     * 设置默认值。
     */
    void setDefaultValue(T defaultValue) {
        this.defaultValue = defaultValue;
    }

    /**
     * 将配置项标记为可选配置。
     */
    void setOptional() {
        this.isOptional = true;
    }

    /**
     * 将配置项标记为无默认值。
     */
    void setHasNoDefault() {
        this.hasNoDefault = true;
    }

    /**
     * 设置配置值校验器。
     */
    void setValidator(Consumer<T> validator) {
        this.validator = validator;
    }

    /**
     * 定义配置值校验规则。
     *
     * @param checkValueFunc 校验函数
     * @param errorMsg 校验失败时的错误信息
     * @return 当前配置项
     */
    public ConfigEntry<T> checkValue(
            Function<T, Boolean> checkValueFunc,
            String errorMsg) {

        setValidator(value -> {
            if (!checkValueFunc.apply(value)) {
                throw new IllegalArgumentException(
                        "配置项 " + key + " 校验失败，" + errorMsg);
            }
        });

        return this;
    }

    /**
     * 将逗号分隔的字符串转换为指定类型的集合。
     *
     * <p>自动去除元素首尾空格，并忽略空元素。
     *
     * @param str 原始字符串
     * @param converter 元素转换器
     * @return 转换后的集合
     */
    public List<T> strToSeq(
            String str,
            Function<String, T> converter) {

        if (str == null || str.trim().isEmpty()) {
            return Collections.emptyList();
        }

        return Arrays.stream(str.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(converter)
                .collect(Collectors.toList());
    }

    /**
     * 将指定类型的集合转换为逗号分隔的字符串。
     *
     * @param seq 配置值集合
     * @param converter 元素转换器
     * @return 转换后的字符串
     */
    public String seqToStr(
            List<T> seq,
            Function<T, String> converter) {

        return seq.stream()
                .filter(Objects::nonNull)
                .map(converter)
                .collect(Collectors.joining(","));
    }

    /**
     * 根据当前配置项的基本信息创建一个新的配置项。
     *
     * <p>允许新配置项具有不同的泛型类型。
     */
    private <R> ConfigEntry<R> newEntry() {
        return new ConfigEntry<>(
                key,
                version,
                doc,
                alternatives,
                isPublic,
                isDeprecated);
    }

    /**
     * 复制当前配置项的基本信息、类型转换器和校验器。
     */
    private ConfigEntry<T> copyTypedEntry() {

        ConfigEntry<T> entry = newEntry();

        entry.setValueConverter(valueConverter);
        entry.setStringConverter(stringConverter);
        entry.setValidator(validator);

        return entry;
    }

    /**
     * 将普通配置项转换为集合类型的配置项。
     *
     * <p>例如 ConfigEntry&lt;Integer&gt;
     * 转换为 ConfigEntry&lt;List&lt;Integer&gt;&gt;。
     *
     * @return 集合类型的配置项
     */
    public ConfigEntry<List<T>> toSequence() {

        ConfigEntry<List<T>> entry = newEntry();

        Function<String, T> elementConverter;

        if (validator == null) {
            elementConverter = valueConverter;
        } else {
            elementConverter = value -> {
                T convertedValue = valueConverter.apply(value);
                validator.accept(convertedValue);
                return convertedValue;
            };
        }

        entry.setValueConverter(
                str -> strToSeq(str, elementConverter));

        entry.setStringConverter(
                values -> values == null
                        ? null
                        : seqToStr(values, stringConverter));

        return entry;
    }

    /**
     * 创建一个具有默认值的配置项。
     *
     * @param defaultValue 默认值
     * @return 新的配置项
     */
    public ConfigEntry<T> createWithDefault(T defaultValue) {

        ConfigEntry<T> entry = copyTypedEntry();

        entry.setDefaultValue(defaultValue);

        return entry;
    }

    /**
     * 创建一个 Optional 类型的配置项。
     *
     * @return 可选配置项
     */
    public ConfigEntry<Optional<T>> createWithOptional() {

        ConfigEntry<Optional<T>> entry = newEntry();

        entry.setValueConverter(
                value -> Optional.ofNullable(
                        valueConverter.apply(value)));

        entry.setStringConverter(
                value -> value.map(stringConverter)
                        .orElse(null));

        entry.setOptional();

        entry.setValidator(value -> {
            if (validator != null) {
                value.ifPresent(validator);
            }
        });

        return entry;
    }

    /**
     * 创建一个没有默认值的配置项。
     *
     * @return 新的配置项
     */
    public ConfigEntry<T> create() {

        ConfigEntry<T> entry = copyTypedEntry();

        entry.setHasNoDefault();

        return entry;
    }

    /**
     * 从配置集合中读取当前配置项的值。
     *
     * <p>优先读取当前配置项的 key，
     * 如果不存在，则依次尝试读取历史配置别名。
     *
     * @param properties 配置集合
     * @return 转换后的配置值
     */
    public T readFrom(Map<String, String> properties) {

        // 1. 优先读取当前配置项
        String value = properties.get(key);

        // 2. 尝试读取历史配置别名
        if (value == null) {
            for (String alternative : alternatives) {

                value = properties.get(alternative);

                if (value != null) {
                    break;
                }
            }
        }

        // 3. 配置项不存在时的处理
        if (value == null) {

            // 存在默认值，直接返回
            if (defaultValue != null) {
                return defaultValue;
            }

            // 显式声明无默认值
            if (hasNoDefault) {

                if (validator != null) {
                    validator.accept(null);
                }

                return null;
            }

            // 非 Optional 配置项
            if (!isOptional) {
                throw new NoSuchElementException(
                        "缺少配置项 " + key);
            }
        }

        // 4. 执行类型转换
        T convertedValue = valueConverter.apply(value);

        // 5. 转换结果为空时，尝试使用默认值
        if (convertedValue == null && defaultValue != null) {
            return defaultValue;
        }

        // 6. 执行配置值校验
        if (validator != null) {
            validator.accept(convertedValue);
        }

        // 7. 返回最终配置值
        return convertedValue;
    }

    /**
     * 将指定类型的配置值写入配置集合。
     *
     * @param properties 配置集合
     * @param value 配置值
     */
    public void writeTo(
            Map<String, String> properties,
            T value) {

        String stringValue = stringConverter.apply(value);

        if (stringValue == null) {
            LOG.warning(
                    "配置项 " + key
                            + " 转换结果为 null，跳过写入");
            return;
        }

        properties.put(key, stringValue);
    }
}