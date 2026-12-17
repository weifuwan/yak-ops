/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.flink.cdc.connectors.jdbc.postgres.type;

import org.apache.flink.cdc.common.types.BigIntType;
import org.apache.flink.cdc.common.types.BinaryType;
import org.apache.flink.cdc.common.types.BooleanType;
import org.apache.flink.cdc.common.types.CharType;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypeDefaultVisitor;
import org.apache.flink.cdc.common.types.DateType;
import org.apache.flink.cdc.common.types.DecimalType;
import org.apache.flink.cdc.common.types.DoubleType;
import org.apache.flink.cdc.common.types.FloatType;
import org.apache.flink.cdc.common.types.IntType;
import org.apache.flink.cdc.common.types.LocalZonedTimestampType;
import org.apache.flink.cdc.common.types.SmallIntType;
import org.apache.flink.cdc.common.types.TimeType;
import org.apache.flink.cdc.common.types.TimestampType;
import org.apache.flink.cdc.common.types.TinyIntType;
import org.apache.flink.cdc.common.types.VarBinaryType;
import org.apache.flink.cdc.common.types.VarCharType;
import org.apache.flink.cdc.common.types.ZonedTimestampType;

/** Maps CDC logical types to PostgreSQL column types. */
public final class PostgreSqlTypeTransformer extends DataTypeDefaultVisitor<String> {

    private static final int MAX_VARCHAR_LENGTH = 10_485_760;

    @Override
    public String visit(CharType type) {
        return type.getLength() > MAX_VARCHAR_LENGTH
                ? "TEXT"
                : String.format("CHAR(%d)", type.getLength());
    }

    @Override
    public String visit(VarCharType type) {
        int length = type.getLength();
        return length > 0 && length <= MAX_VARCHAR_LENGTH
                ? String.format("VARCHAR(%d)", length)
                : "TEXT";
    }

    @Override
    public String visit(BooleanType type) {
        return "BOOLEAN";
    }

    @Override
    public String visit(DecimalType type) {
        return String.format("NUMERIC(%d,%d)", type.getPrecision(), type.getScale());
    }

    @Override
    public String visit(TinyIntType type) {
        // PostgreSQL has no TINYINT type.
        return "SMALLINT";
    }

    @Override
    public String visit(SmallIntType type) {
        return "SMALLINT";
    }

    @Override
    public String visit(IntType type) {
        return "INTEGER";
    }

    @Override
    public String visit(BigIntType type) {
        return "BIGINT";
    }

    @Override
    public String visit(FloatType type) {
        return "REAL";
    }

    @Override
    public String visit(DoubleType type) {
        return "DOUBLE PRECISION";
    }

    @Override
    public String visit(BinaryType type) {
        return "BYTEA";
    }

    @Override
    public String visit(VarBinaryType type) {
        return "BYTEA";
    }

    @Override
    public String visit(DateType type) {
        return "DATE";
    }

    @Override
    public String visit(TimeType type) {
        return type.getPrecision() > 0
                ? String.format("TIME(%d)", type.getPrecision())
                : "TIME";
    }

    @Override
    public String visit(TimestampType type) {
        return type.getPrecision() > 0
                ? String.format("TIMESTAMP(%d) WITHOUT TIME ZONE", type.getPrecision())
                : "TIMESTAMP WITHOUT TIME ZONE";
    }

    @Override
    public String visit(LocalZonedTimestampType type) {
        return type.getPrecision() > 0
                ? String.format("TIMESTAMP(%d) WITH TIME ZONE", type.getPrecision())
                : "TIMESTAMP WITH TIME ZONE";
    }

    @Override
    public String visit(ZonedTimestampType type) {
        return type.getPrecision() > 0
                ? String.format("TIMESTAMP(%d) WITH TIME ZONE", type.getPrecision())
                : "TIMESTAMP WITH TIME ZONE";
    }

    @Override
    protected String defaultMethod(DataType dataType) {
        throw new UnsupportedOperationException("Unsupported PostgreSQL CDC data type " + dataType);
    }
}
