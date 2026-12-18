import { sourceProfile } from "@/service/data-sync/connectors/registry";
import { useEditorDataSources } from "../connectors/use-editor-data-sources";
import { useConnectors } from "../connectors/use-connectors";
import { normalizeDataSourceType } from "@/app/datasource/constants";
import type { TaskEditorProps } from "./editor-types";
import {
  endpointNamespace,
  setPipelineDatasource,
  setPipelineDatabaseScope,
  setPipelineSinkDatabase,
  type PipelineDefinition,
} from "@/service/data-sync/native-pipeline";
import type { DataSyncScope } from "@/service/data-sync";
import { modes } from "../modes";

export function useEditorEndpoints(
  { initialDraft, connections = [] }: TaskEditorProps,
  definition: PipelineDefinition,
  scope: DataSyncScope,
  edit: (value: PipelineDefinition) => void,
  setError: (message: string) => void,
) {
  const { dataSources, dataSourcesLoading, dataSourcesError, loadDataSources } =
    useEditorDataSources(connections);
  const { registry, query } = useConnectors();
  const sourceConnector = sourceProfile(definition.source.type);
  const syncType = sourceConnector.mode;
  const mode = modes[syncType];
  const sourceId = definition.source["datasource-id"];
  const sinkId = definition.sink["datasource-id"];
  const sourceDatasource = dataSources.find((item) => item.id === sourceId);
  const sinkDatasource = dataSources.find((item) => item.id === sinkId);

  const sourceType = sourceDatasource?.dbType || initialDraft?.sourceType || "";
  const sinkType = sinkDatasource?.dbType || initialDraft?.targetType || "";

  const source = registry.source(sourceType, syncType, definition.source.type);
  const sink = registry.sink(sinkType, definition.sink.type);
  const sourceDataSources = source
    ? dataSources.filter(
        (item) => normalizeDataSourceType(item.dbType) === normalizeDataSourceType(sourceType),
      )
    : [];
  const targetDataSources = sink
    ? dataSources.filter(
        (item) => normalizeDataSourceType(item.dbType) === normalizeDataSourceType(sinkType),
      )
    : [];
  const error =
    dataSourcesError ||
    (query.isError ? "同步连接器能力加载失败，请重试" : "") ||
    (query.isSuccess && (!source || !sink)
      ? "当前环境不支持任务使用的来源或目标连接器，配置仅供查看。"
      : "") ||
    (sourceDatasource?.database && !endpointNamespace(sourceDatasource)
      ? "请在来源数据源中配置 Schema"
      : "") ||
    (sinkDatasource?.database && !endpointNamespace(sinkDatasource)
      ? "请在目标数据源中配置 Schema"
      : "");
  const changeSource = (id: string) => {
    const source = dataSources.find((item) => item.id === id);
    const next = setPipelineDatasource(definition, "source", id);
    if (
      scope !== "DATABASE" ||
      mode.database === "fixed" ||
      !source ||
      !endpointNamespace(source)
    ) {
      edit(next);
      return;
    }
    try {
      edit(setPipelineDatabaseScope(next, source, sinkDatasource));
    } catch (failure) {
      edit(next);
      setError(failure instanceof Error ? failure.message : "来源数据源配置无效");
    }
  };

  const changeSink = (id: string) => {
    const target = dataSources.find((item) => item.id === id);
    const next = setPipelineDatasource(definition, "sink", id);
    edit(setPipelineSinkDatabase(next, target ?? {}));
  };

  return {
    source,
    sourceConnector,
    sink,
    mode,
    syncType,
    sourceType,
    sinkType,
    sourceDatasource,
    sinkDatasource,
    sourceId,
    sinkId,
    sourceDataSources,
    targetDataSources,
    changeSource,
    changeSink,
    dataSourcesLoading: dataSourcesLoading || query.isPending,
    dataSourcesError: error,
    loadDataSources: () => {
      void loadDataSources();
      void query.refetch();
    },
  };
}
