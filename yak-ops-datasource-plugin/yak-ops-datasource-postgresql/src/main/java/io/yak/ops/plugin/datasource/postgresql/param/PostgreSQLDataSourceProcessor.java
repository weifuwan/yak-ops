package io.yak.ops.plugin.datasource.postgresql.param;

import io.yak.ops.common.constants.Constants;
import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.datasource.api.constants.DataSourceConstants;
import io.yak.ops.plugin.datasource.api.catalog.CatalogPath;
import io.yak.ops.plugin.datasource.api.datasource.AbstractDataSourceProcessor;
import io.yak.ops.plugin.datasource.api.datasource.BaseDataSourceParamDTO;
import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.datasource.ConnectionProperty;
import io.yak.ops.plugin.datasource.postgresql.catalog.PostgreSQLDataSourceCatalog;
import io.yak.ops.plugin.datasource.api.datasource.JdbcDriverConnectionProvider;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.spi.enums.DbType;

import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.alibaba.druid.sql.parser.SQLParserUtils;
import com.google.auto.service.AutoService;
import com.google.common.net.UrlEscapers;

@AutoService(DataSourceProcessor.class)
public class PostgreSQLDataSourceProcessor extends AbstractDataSourceProcessor {

    private final PostgreSQLDataSourceCatalog catalog = new PostgreSQLDataSourceCatalog();

    @Override
    public List<ConnectionProperty> getConnectionProperties() {
        return catalog.getConnectionProperties();
    }

    @Override
    public PostgreSQLDataSourceCatalog getCatalog() {
        return catalog;
    }

    @Override
    public BaseDataSourceParamDTO castDatasourceParamDTO(String paramJson) {
        return JSONUtils.parseObject(paramJson, PostgreSQLDataSourceParamDTO.class);
    }

    @Override
    public BaseDataSourceParamDTO createDatasourceParamDTO(String connectionJson) {
        PostgreSQLConnectionParam connectionParams = (PostgreSQLConnectionParam) createConnectionParams(connectionJson);
        PostgreSQLDataSourceParamDTO postgreSqlDatasourceParamDTO = new PostgreSQLDataSourceParamDTO();
        postgreSqlDatasourceParamDTO.setDatabase(connectionParams.getDatabase());
        postgreSqlDatasourceParamDTO.setSchema(connectionParams.getSchema());
        postgreSqlDatasourceParamDTO.setUserName(connectionParams.getUser());
        postgreSqlDatasourceParamDTO.setOther(connectionParams.getOther());

        String address = connectionParams.getAddress();
        String[] hostSeperator = address.split(Constants.DOUBLE_SLASH);
        String[] hostPortArray = hostSeperator[hostSeperator.length - 1].split(Constants.COMMA);
        postgreSqlDatasourceParamDTO.setHost(hostPortArray[0].split(Constants.COLON)[0]);
        postgreSqlDatasourceParamDTO.setPort(Integer.parseInt(hostPortArray[0].split(Constants.COLON)[1]));

        return postgreSqlDatasourceParamDTO;
    }

    @Override
    public BaseConnectionParam createConnectionParams(BaseDataSourceParamDTO datasourceParam) {
        PostgreSQLDataSourceParamDTO postgreSqlParam = (PostgreSQLDataSourceParamDTO) datasourceParam;
        String address = String.format("%s%s:%s", DataSourceConstants.JDBC_POSTGRESQL, postgreSqlParam.getHost(),
                postgreSqlParam.getPort());
        String jdbcUrl = String.format("%s/%s", address, postgreSqlParam.getDatabase());

        PostgreSQLConnectionParam postgreSqlConnectionParam = new PostgreSQLConnectionParam();
        postgreSqlConnectionParam.setJdbcUrl(jdbcUrl);
        postgreSqlConnectionParam.setAddress(address);
        postgreSqlConnectionParam.setDatabase(postgreSqlParam.getDatabase());
        postgreSqlConnectionParam.setSchema(StringUtils.trimToNull(postgreSqlParam.getSchema()));
        postgreSqlConnectionParam.setUser(postgreSqlParam.getUserName());
        postgreSqlConnectionParam.setPassword(PasswordUtils.encodePassword(postgreSqlParam.getPassword()));
        postgreSqlConnectionParam.setDriverClassName(getDatasourceDriver());
        postgreSqlConnectionParam.setValidationQuery(getValidationQuery());
        Map<String, String> other = postgreSqlParam.getOther();
        if (postgreSqlConnectionParam.getSchema() != null && MapUtils.isNotEmpty(other)) {
            other = new LinkedHashMap<>(other);
            other.remove("currentSchema");
        }
        postgreSqlConnectionParam.setOther(other);

        return postgreSqlConnectionParam;
    }

    @Override
    public ConnectionParam createConnectionParams(String connectionJson) {
        return JSONUtils.parseObject(connectionJson, PostgreSQLConnectionParam.class);
    }

    @Override
    public String getDatasourceDriver() {
        return DataSourceConstants.ORG_POSTGRESQL_DRIVER;
    }

    @Override
    public String getValidationQuery() {
        return DataSourceConstants.POSTGRESQL_VALIDATION_QUERY;
    }

    @Override
    public String getJdbcUrl(ConnectionParam connectionParam) {
        PostgreSQLConnectionParam postgreSqlConnectionParam = (PostgreSQLConnectionParam) connectionParam;
        Map<String, String> other = postgreSqlConnectionParam.getOther();
        String schema = StringUtils.trimToNull(postgreSqlConnectionParam.getSchema());
        if (schema != null) {
            Map<String, String> properties = new LinkedHashMap<>();
            if (MapUtils.isNotEmpty(other)) {
                properties.putAll(other);
            }
            String searchPath = schema.matches("[a-z_][a-z0-9_]*")
                    ? schema : "\"" + schema.replace("\"", "\"\"") + "\"";
            properties.put("currentSchema", UrlEscapers.urlFormParameterEscaper().escape(searchPath));
            other = properties;
        }
        if (MapUtils.isNotEmpty(other)) {
            return String.format("%s?%s", postgreSqlConnectionParam.getJdbcUrl(), transformOther(other));
        }
        return postgreSqlConnectionParam.getJdbcUrl();
    }

    @Override
    public String getDatasourceUniqueId(ConnectionParam connectionParam, DbType dbType) {
        String id = super.getDatasourceUniqueId(connectionParam, dbType);
        String schema = StringUtils.trimToNull(((PostgreSQLConnectionParam) connectionParam).getSchema());
        return schema == null ? id : id + "@currentSchema=" + UrlEscapers.urlFormParameterEscaper().escape(schema);
    }

    @Override
    public Connection getConnection(ConnectionParam connectionParam) throws SQLException {
        PostgreSQLConnectionParam postgreSqlConnectionParam = (PostgreSQLConnectionParam) connectionParam;
        return JdbcDriverConnectionProvider.builder()
                .jdbcDriverClassName(getDatasourceDriver())
                .jdbcUrl(getJdbcUrl(postgreSqlConnectionParam))
                .username(postgreSqlConnectionParam.getUser())
                .password(PasswordUtils.decodePassword(postgreSqlConnectionParam.getPassword()))
                .build()
                .getConnection();
    }

    @Override
    public Connection getConnection(ConnectionParam connectionParam, CatalogPath path) throws SQLException {
        if (path == null || path.getDatabase() == null
                || !(connectionParam instanceof PostgreSQLConnectionParam)) {
            return getConnection(connectionParam);
        }
        PostgreSQLConnectionParam source = (PostgreSQLConnectionParam) connectionParam;
        if (source.getDatabase() == null || !path.getDatabase().equals(source.getDatabase())) {
            throw new IllegalArgumentException("Catalog database '" + path.getDatabase()
                    + "' is outside the configured datasource database '" + source.getDatabase() + "'");
        }
        return getConnection(connectionParam);
    }

    @Override
    public DbType getDbType() {
        return DbType.POSTGRESQL;
    }

    @Override
    public DataSourceProcessor create() {
        return new PostgreSQLDataSourceProcessor();
    }

    @Override
    public List<String> splitAndRemoveComment(String sql) {
        String cleanSQL = SQLParserUtils.removeComment(sql, com.alibaba.druid.DbType.postgresql);
        return splitSqlRespectingDollarQuotes(cleanSQL);
    }

    private int findNextDollar(String sql, int from) {
        for (int i = from; i < sql.length(); i++) {
            if (sql.charAt(i) == '$') {
                return i;
            }
            if (!Character.isLetterOrDigit(sql.charAt(i))) {
                break; // Not a valid dollar tag
            }
        }
        return -1;
    }

    private int findClosingTag(String sql, int startIndex, String tag) {
        boolean inString = false;

        for (int i = startIndex; i <= sql.length() - tag.length(); i++) {
            char ch = sql.charAt(i);

            if (ch == '\'') {
                // Handle escaped quote: ''
                if (i + 1 < sql.length() && sql.charAt(i + 1) == '\'') {
                    i++; // skip escaped quote
                } else {
                    inString = !inString;
                }
            }

            if (!inString && sql.startsWith(tag, i)) {
                return i;
            }
        }

        return -1;
    }

    private List<String> splitSqlRespectingDollarQuotes(String sql) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean insideDollarBlock = false;
        String dollarTag = null;
        int i = 0;

        while (i < sql.length()) {
            char ch = sql.charAt(i);

            // Detect start of dollar-quote block (e.g. $DO$, $func$)
            if (!insideDollarBlock && ch == '$') {
                int tagEnd = findNextDollar(sql, i + 1);
                if (tagEnd > i) {
                    String potentialTag = sql.substring(i, tagEnd + 1);
                    int closingIndex = findClosingTag(sql, tagEnd + 1, potentialTag);
                    if (closingIndex != -1) {
                        // We're starting a dollar block
                        insideDollarBlock = true;
                        dollarTag = potentialTag;
                        current.append(dollarTag);
                        i = tagEnd + 1;
                        continue;
                    }
                }
            }

            // Detect end of dollar-quote block
            if (insideDollarBlock && dollarTag != null && sql.startsWith(dollarTag, i)) {
                insideDollarBlock = false;
                current.append(dollarTag);
                i += dollarTag.length();
                continue;
            }

            // Split only outside of a dollar block
            if (!insideDollarBlock && ch == ';') {
                result.add(current.toString().trim());
                current.setLength(0);
                i++;
                continue;
            }

            current.append(ch);
            i++;
        }

        if (!current.toString().trim().isEmpty()) {
            result.add(current.toString().trim());
        }

        return result;
    }

    private String transformOther(Map<String, String> otherMap) {
        if (MapUtils.isEmpty(otherMap)) {
            return null;
        }
        List<String> otherList = new ArrayList<>();
        otherMap.forEach((key, value) -> otherList.add(String.format("%s=%s", key, value)));
        return String.join("&", otherList);
    }

}
