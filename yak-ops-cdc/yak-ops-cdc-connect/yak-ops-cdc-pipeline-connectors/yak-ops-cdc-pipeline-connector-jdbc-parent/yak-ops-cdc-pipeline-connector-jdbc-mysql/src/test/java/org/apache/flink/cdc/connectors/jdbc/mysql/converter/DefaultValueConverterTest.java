package org.apache.flink.cdc.connectors.jdbc.mysql.converter;

import org.apache.flink.cdc.common.types.DataTypes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class DefaultValueConverterTest {

    private final DefaultValueConverter converter = new DefaultValueConverter();

    @Test
    void convertsStringAndEscapesQuotes() {
        DefaultValueResult result =
                converter.convert("'O''Reilly'", DataTypes.VARCHAR(80));

        assertEquals(DefaultValueResult.Status.SUPPORTED, result.getStatus());
        assertEquals("'O''Reilly'", result.getExpression());
    }

    @Test
    void convertsNumericAndBooleanLiterals() {
        assertEquals(
                "42",
                converter.convert("42", DataTypes.INT()).getExpression());
        assertEquals(
                "-12.50",
                converter.convert("-12.50", DataTypes.DECIMAL(8, 2)).getExpression());
        assertEquals(
                "TRUE",
                converter.convert("TRUE", DataTypes.BOOLEAN()).getExpression());
    }

    @Test
    void convertsTemporalExpressionsOnlyForCompatibleTypes() {
        assertEquals(
                "CURRENT_TIMESTAMP(3)",
                converter.convert("CURRENT_TIMESTAMP(3)", DataTypes.TIMESTAMP(3))
                        .getExpression());
        assertEquals(
                "CURRENT_TIMESTAMP(3)",
                converter.convert("CURRENT_TIMESTAMP", DataTypes.TIMESTAMP(3))
                        .getExpression());
        assertEquals(
                "CURRENT_TIMESTAMP",
                converter.convert("CURRENT_TIMESTAMP(0)", DataTypes.TIMESTAMP(3))
                        .getExpression());
        assertEquals(
                "CURRENT_DATE",
                converter.convert("CURRENT_DATE", DataTypes.DATE()).getExpression());
        assertEquals(
                "CURRENT_TIME",
                converter.convert("CURRENT_TIME", DataTypes.TIME(0)).getExpression());
        assertEquals(
                DefaultValueResult.Status.UNSUPPORTED,
                converter.convert("CURRENT_DATE", DataTypes.TIMESTAMP(3)).getStatus());
    }

    @Test
    void convertsPostgresTypedStringLiterals() {
        assertEquals(
                "'Yak'",
                converter.convert("'Yak'::character varying", DataTypes.VARCHAR(40))
                        .getExpression());
        assertEquals(
                "'2025-01-01'",
                converter.convert("'2025-01-01'::date", DataTypes.DATE()).getExpression());
        assertEquals(
                "42",
                converter.convert("42::integer", DataTypes.INT()).getExpression());
    }

    @Test
    void supportsUuidCastAsStringLiteral() {
        assertEquals(
                "'f47ac10b-58cc-4372-a567-0e02b2c3d479'",
                converter.convert(
                                "'f47ac10b-58cc-4372-a567-0e02b2c3d479'::uuid",
                                DataTypes.VARCHAR(36))
                        .getExpression());
    }

    @Test
    void supportsNowAndNullExpressions() {
        assertEquals(
                "CURRENT_TIMESTAMP(3)",
                converter.convert("now()", DataTypes.TIMESTAMP(3)).getExpression());
        assertEquals(
                "NULL",
                converter.convert("NULL", DataTypes.VARCHAR(20)).getExpression());
    }

    @Test
    void rejectsUnknownFunctionsInsteadOfCopyingThemToDdl() {
        DefaultValueResult result =
                converter.convert("uuid_generate_v4()", DataTypes.VARCHAR(36));

        assertEquals(DefaultValueResult.Status.UNSUPPORTED, result.getStatus());
        assertNotNull(result.getReason());
        assertEquals(
                DefaultValueResult.Status.UNSUPPORTED,
                converter.convert("nextval('orders_id_seq'::regclass)", DataTypes.BIGINT()).getStatus());
        assertEquals(
                DefaultValueResult.Status.UNSUPPORTED,
                converter.convert("gen_random_uuid()", DataTypes.VARCHAR(36)).getStatus());
    }

    @Test
    void rejectsNullDefaultForNotNullColumn() {
        assertEquals(
                DefaultValueResult.Status.INVALID,
                converter.convert("NULL", DataTypes.VARCHAR(20).notNull()).getStatus());
    }

    @Test
    void rejectsNumericAndTemporalTypeMismatches() {
        assertEquals(
                DefaultValueResult.Status.INVALID,
                converter.convert("12", DataTypes.VARCHAR(20)).getStatus());
        assertEquals(
                DefaultValueResult.Status.INVALID,
                converter.convert("CURRENT_DATE", DataTypes.TIMESTAMP(3)).getStatus());
    }

    @Test
    void rejectsTypeMismatchedLiteral() {
        DefaultValueResult result =
                converter.convert("'not-a-number'", DataTypes.INT());

        assertEquals(DefaultValueResult.Status.INVALID, result.getStatus());
    }
}
