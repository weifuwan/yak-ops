package io.yak.ops.plugin.task.datasync;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.spi.enums.DbType;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

/** Doris Pipeline Sink connection adapter backed by the Yak Ops Doris datasource. */
public final class DorisDataSyncSinkProvider implements DataSyncSinkProvider {

    private static final int DEFAULT_FE_HTTP_PORT = 8030;

    @Override
    public DbType getDbType() {
        return DbType.DORIS;
    }

    @Override
    public String getConnectorType() {
        return "doris";
    }

    @Override
    public Map<String, String> connectionOptions(DataSourceParameters sink) {
        DataSourceProcessor processor = DataSourceUtils.getDatasourceProcessor(sink.getType());
        if (processor == null) {
            throw new IllegalStateException("Doris datasource plugin is not installed");
        }

        ConnectionParam decoded = processor.createConnectionParams(sink.getConnectionParams());
        if (!(decoded instanceof BaseConnectionParam)) {
            throw new IllegalArgumentException("Doris sink returned unsupported connection parameters");
        }

        BaseConnectionParam params = (BaseConnectionParam) decoded;
        String username = params.getUser();
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException("Doris sink requires a datasource username");
        }

        JsonNode rawParameters = JSONUtils.parseObject(sink.getConnectionParams(), JsonNode.class);
        int feHttpPort = resolveFeHttpPort(rawParameters);

        Map<String, String> options = new LinkedHashMap<>();
        options.put("fenodes", toFeNodes(params.getAddress(), feHttpPort));
        options.put("username", username);
        String password = PasswordUtils.decodePassword(params.getPassword());
        if (password != null && !password.isEmpty()) {
            options.put("password", password);
        }
        // Let FE redirect Stream Load requests to the actual BE nodes.
        options.put("auto-redirect", "true");

        String jdbcUrl = processor.getJdbcUrl(decoded);
        if (jdbcUrl != null && !jdbcUrl.trim().isEmpty()) {
            options.put("jdbc-url", jdbcUrl);
        }
        return options;
    }

    private static int resolveFeHttpPort(JsonNode rawParameters) {
        JsonNode configured = rawParameters == null ? null : rawParameters.get("httpPort");
        if (configured == null || configured.isNull()) {
            return DEFAULT_FE_HTTP_PORT;
        }

        final int port;
        try {
            if (configured.isNumber()) {
                if (!configured.isIntegralNumber()) {
                    throw new NumberFormatException("fractional port");
                }
                port = configured.asInt();
            } else if (configured.isTextual()) {
                port = Integer.parseInt(configured.asText().trim());
            } else {
                throw new NumberFormatException("unsupported port value");
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Doris FE HTTP port must be an integer", exception);
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Doris FE HTTP port must be between 1 and 65535");
        }
        return port;
    }

    private static String toFeNodes(String address, int httpPort) {
        if (address == null || address.trim().isEmpty()) {
            throw new IllegalArgumentException("Doris datasource FE address is required");
        }

        String authority = address.trim();
        int schemeSeparator = authority.indexOf("://");
        if (schemeSeparator >= 0) {
            authority = authority.substring(schemeSeparator + 3);
        }
        int pathSeparator = authority.indexOf('/');
        if (pathSeparator >= 0) {
            authority = authority.substring(0, pathSeparator);
        }
        if (authority.trim().isEmpty()) {
            throw new IllegalArgumentException("Doris datasource FE address is invalid");
        }

        String[] endpoints = authority.split(",");
        StringBuilder result = new StringBuilder();
        for (String endpoint : endpoints) {
            String value = endpoint.trim();
            if (value.isEmpty()) {
                throw new IllegalArgumentException("Doris datasource FE address is invalid");
            }
            String host;
            if (value.startsWith("[")) {
                int closingBracket = value.indexOf(']');
                if (closingBracket < 0) {
                    throw new IllegalArgumentException("Doris datasource FE address is invalid");
                }
                host = value.substring(0, closingBracket + 1);
            } else {
                int portSeparator = value.lastIndexOf(':');
                host = portSeparator > 0 ? value.substring(0, portSeparator) : value;
            }
            if (host.trim().isEmpty()) {
                throw new IllegalArgumentException("Doris datasource FE address is invalid");
            }
            if (result.length() > 0) {
                result.append(',');
            }
            result.append(host).append(':').append(httpPort);
        }
        return result.toString();
    }
}
