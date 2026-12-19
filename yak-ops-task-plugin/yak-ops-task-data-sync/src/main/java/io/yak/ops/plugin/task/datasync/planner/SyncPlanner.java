package io.yak.ops.plugin.task.datasync.planner;

import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.connector.ConnectorOption;
import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;
import io.yak.ops.plugin.task.datasync.connector.TableNamespace;
import io.yak.ops.plugin.task.datasync.connector.sink.SinkProvider;
import io.yak.ops.plugin.task.datasync.connector.source.SourceProvider;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Column;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Endpoint;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Intent;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Mode;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Scope;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Strategy;
import io.yak.ops.plugin.task.datasync.definition.SyncDefinition.Table;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SyncPlanner {

    private final ConnectorRegistry registry;

    public SyncPlanner(ConnectorRegistry registry) {
        this.registry = registry;
    }

    public SyncPlan plan(SyncDefinition request, DataSourceParameters from, DataSourceParameters to) {
        Intent form = request.intent();
        require(form != null && Integer.valueOf(2).equals(form.version()), "intent.version");
        require(request.scope() != null && form.mode() != null && form.strategy() != null, "scope / mode / strategy");
        require(form.source() != null && form.sink() != null, "source / sink");
        require(form.schema() != null && form.execution() != null, "schema / execution");
        require(form.tables() != null && form.excludeTables() != null, "tables / excludeTables");
        SourceProvider reader = registry.source(from.getType(), required(form.source().type(), "source.type"));
        SinkProvider writer = registry.sink(to.getType(), required(form.sink().type(), "sink.type"));
        require(reader.mode() == form.mode(), "来源连接器与同步模式不匹配");
        require(form.mode() == Mode.REALTIME || form.strategy() == Strategy.FULL, "离线同步只支持全量");
        validateOptions(form.source(), reader.getOptions(), reader.getCustomOptionPrefixes());
        validateOptions(form.sink(), writer.getOptions(), writer.getCustomOptionPrefixes());

        TableNamespace source = reader.namespace(from);
        TableNamespace target = writer.namespace(to);
        boolean dynamic = request.scope() == Scope.DATABASE && form.mode() == Mode.REALTIME;
        List<String> exclusions = new ArrayList<>();
        if (dynamic) {
            require(form.tables().isEmpty(), "动态整库不接受固定映射");
            require(form.excludeTables().isEmpty() || reader.supportsTableExclusions(), "来源不支持排除表");
            for (String name : form.excludeTables()) {
                exclusions.add(source.qualify(name));
            }
        } else {
            require(form.excludeTables().isEmpty(), "仅实时整库支持排除表");
            int count = form.tables().size();
            require(count > 0, "请选择来源表");
            require(request.scope() != Scope.SINGLE_TABLE || count == 1, "单表同步只能选择一张表");
            require(request.scope() != Scope.MULTI_TABLE || count >= 2, "多表同步至少选择两张表");
        }
        List<SyncPlan.Mapping> mappings = new ArrayList<>();
        Set<String> sources = new HashSet<>();
        Set<String> targets = new HashSet<>();
        for (Table table : form.tables()) {
            require(table != null && table.source() != null, "tables.source");
            String path = source.resolveTable(table.source());
            String name = table.target();
            if (name == null || name.isBlank()) {
                name = table.source().table();
            }
            String destination = target.qualify(name.trim());
            require(sources.add(path), "重复来源表 " + path);
            require(targets.add(destination), "重复目标表 " + destination);
            if (table.chunkKey() != null && !table.chunkKey().isBlank()) {
                require(reader.supportsChunkKey(), "当前来源不支持切分列");
                require(!table.chunkKey().contains(";") && !table.chunkKey().contains(":"), "chunkKey");
            }
            validateColumns(table);
            mappings.add(new SyncPlan.Mapping(path, destination, table));
        }
        return new SyncPlan(new SyncDefinition(request.scope(), form, null), source.path(), target.path(),
                dynamic, mappings, exclusions, reader.supportsSchemaEvolution(), reader.getInitialOptions());
    }

    private static void validateOptions(Endpoint endpoint, List<ConnectorOption> options, List<String> prefixes) {
        require(required(endpoint.datasourceId(), "datasourceId").matches("[1-9][0-9]*"), "datasourceId");
        require(endpoint.options() != null, "options");
        endpoint.options().forEach((key, value) -> {
            require(options.stream().anyMatch(option -> key.equals(option.getKey()))
                    || prefixes.stream().anyMatch(key::startsWith), "不支持的连接器参数 " + key);
            require(value != null && value.isValueNode() && !value.isNull(), key);
        });
    }

    private static void validateColumns(Table table) {
        if (table.columns() == null) {
            return;
        }
        require(!table.columns().isEmpty(), "至少保留一个同步字段");
        require(table.projection() == null || table.projection().isBlank(), "字段映射和自定义投影不能同时设置");
        Set<String> targets = new HashSet<>();
        for (Column field : table.columns()) {
            require(field != null, "columns");
            required(field.source(), "columns.source");
            String name = required(field.target(), "columns.target");
            require(targets.add(name.trim().toLowerCase(Locale.ROOT)), "重复目标字段 " + name);
        }
    }

    private static String required(String value, String key) {
        require(value != null && !value.isBlank(), key + " 不能为空");
        return value;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
