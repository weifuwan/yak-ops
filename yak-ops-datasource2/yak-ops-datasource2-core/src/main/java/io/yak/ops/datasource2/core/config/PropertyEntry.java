/*
 * Adapted from Apache Gravitino PropertyEntry.java (8975bbaf).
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
 * Modified for Yak-Ops: package, validation and factory methods.
 */

package io.yak.ops.datasource2.core.connector;

import java.util.function.Function;

/**
 * 属性元数据定义。
 *
 * <p>用于描述单个属性的基本信息、数据类型、
 * 默认值、编解码规则以及属性管理规则。
 *
 * @param <T> 属性值的数据类型
 */
public final class PropertyEntry<T> {

    /**
     * 属性名称。
     */
    private final String name;

    /**
     * 属性描述。
     */
    private final String description;

    /**
     * 是否必填。
     */
    private final boolean required;

    /**
     * 创建后是否不可修改。
     */
    private final boolean immutable;

    /**
     * 属性值对应的 Java 类型。
     */
    private final Class<T> javaType;

    /**
     * 属性默认值。
     */
    private final T defaultValue;

    /**
     * 属性解码器，String -> T。
     */
    private final Function<String, T> decoder;

    /**
     * 属性编码器，T -> String。
     */
    private final Function<T, String> encoder;

    /**
     * 是否隐藏属性值。
     */
    private final boolean hidden;

    /**
     * 是否为系统保留属性。
     */
    private final boolean reserved;

    /**
     * 是否为前缀匹配属性。
     */
    private final boolean prefix;

    /**
     * 构建属性元数据。
     */
    private PropertyEntry(Builder<T> b) {

        if (b.name == null || b.name.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "属性名不能为空");
        }

        if (b.description == null
                || b.description.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "属性描述不能为空");
        }

        if (b.javaType == null
                || b.decoder == null
                || b.encoder == null) {
            throw new IllegalArgumentException(
                    "属性类型和编解码器不能为空");
        }

        // 必填属性不能拥有默认值
        if (b.required && b.defaultValue != null) {
            throw new IllegalArgumentException(
                    "必填属性不能设置默认值");
        }

        // 系统保留属性不能要求用户填写
        if (b.required && b.reserved) {
            throw new IllegalArgumentException(
                    "必填属性不能是保留属性");
        }

        // 系统保留属性必须不可修改
        if (b.reserved && !b.immutable) {
            throw new IllegalArgumentException(
                    "保留属性必须不可修改");
        }

        this.name = b.name;
        this.description = b.description;
        this.required = b.required;
        this.immutable = b.immutable;
        this.javaType = b.javaType;
        this.defaultValue = b.defaultValue;
        this.decoder = b.decoder;
        this.encoder = b.encoder;
        this.hidden = b.hidden;
        this.reserved = b.reserved;
        this.prefix = b.prefix;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isRequired() {
        return required;
    }

    public boolean isImmutable() {
        return immutable;
    }

    public Class<T> getJavaType() {
        return javaType;
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public Function<String, T> getDecoder() {
        return decoder;
    }

    public Function<T, String> getEncoder() {
        return encoder;
    }

    public boolean isHidden() {
        return hidden;
    }

    public boolean isReserved() {
        return reserved;
    }

    public boolean isPrefix() {
        return prefix;
    }

    /**
     * 将字符串属性值转换为对应的 Java 类型。
     *
     * @param value 原始属性值
     * @return 转换后的属性值
     */
    public T decode(String value) {
        return decoder.apply(value);
    }

    /**
     * 属性元数据构建器。
     *
     * @param <T> 属性值类型
     */
    public static class Builder<T> {

        private String name;

        private String description;

        private boolean required;

        private boolean immutable;

        private Class<T> javaType;

        private T defaultValue;

        private Function<String, T> decoder;

        private Function<T, String> encoder;

        private boolean hidden;

        private boolean reserved;

        private boolean prefix;

        public Builder<T> withName(String name) {
            this.name = name;
            return this;
        }

        public Builder<T> withDescription(String description) {
            this.description = description;
            return this;
        }

        public Builder<T> withRequired(boolean required) {
            this.required = required;
            return this;
        }

        public Builder<T> withImmutable(boolean immutable) {
            this.immutable = immutable;
            return this;
        }

        public Builder<T> withJavaType(Class<T> javaType) {
            this.javaType = javaType;
            return this;
        }

        public Builder<T> withDefaultValue(T defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }

        public Builder<T> withDecoder(
                Function<String, T> decoder) {
            this.decoder = decoder;
            return this;
        }

        public Builder<T> withEncoder(
                Function<T, String> encoder) {
            this.encoder = encoder;
            return this;
        }

        public Builder<T> withHidden(boolean hidden) {
            this.hidden = hidden;
            return this;
        }

        public Builder<T> withReserved(boolean reserved) {
            this.reserved = reserved;
            return this;
        }

        public Builder<T> withPrefix(boolean prefix) {
            this.prefix = prefix;
            return this;
        }

        public PropertyEntry<T> build() {
            return new PropertyEntry<>(this);
        }
    }

    /**
     * 创建 String 类型的属性定义。
     */
    public static PropertyEntry<String> stringPropertyEntry(
            String name,
            String description,
            boolean required,
            boolean immutable,
            String defaultValue,
            boolean hidden,
            boolean reserved) {

        return new Builder<String>()
                .withName(name)
                .withDescription(description)
                .withRequired(required)
                .withImmutable(immutable)
                .withJavaType(String.class)
                .withDefaultValue(defaultValue)
                .withDecoder(Function.identity())
                .withEncoder(Function.identity())
                .withHidden(hidden)
                .withReserved(reserved)
                .build();
    }

    /**
     * 创建 Integer 类型的属性定义。
     */
    public static PropertyEntry<Integer> integerPropertyEntry(
            String name,
            String description,
            boolean required,
            boolean immutable,
            Integer defaultValue,
            boolean hidden,
            boolean reserved) {

        return new Builder<Integer>()
                .withName(name)
                .withDescription(description)
                .withRequired(required)
                .withImmutable(immutable)
                .withJavaType(Integer.class)
                .withDefaultValue(defaultValue)
                .withDecoder(Integer::parseInt)
                .withEncoder(String::valueOf)
                .withHidden(hidden)
                .withReserved(reserved)
                .build();
    }
}