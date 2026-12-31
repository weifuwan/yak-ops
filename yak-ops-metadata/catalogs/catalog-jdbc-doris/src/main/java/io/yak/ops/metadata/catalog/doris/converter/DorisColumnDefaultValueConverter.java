package io.yak.ops.metadata.catalog.doris.converter;

import io.yak.ops.metadata.catalog.jdbc.converter.JdbcColumnDefaultValueConverter;

public interface DorisColumnDefaultValueConverter extends JdbcColumnDefaultValueConverter {

    String convertExpression(String expression, int precision);
}
