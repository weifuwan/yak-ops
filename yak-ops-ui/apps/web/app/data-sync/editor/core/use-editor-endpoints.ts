import { useEditorDataSources } from "../connectors/use-editor-data-sources";
import { useConnectors } from "../connectors/use-connectors";
import { normalizeDataSourceType } from "@/app/datasource/constants";
import type { TaskEditorProps } from "./editor-types";
import { usesSchema } from "@/service/data-sync/connectors/catalog";
import { selectDatasource, type SyncForm } from "@/service/data-sync/sync-form";
import type { DataSyncScope, DataSyncType } from "@/service/data-sync";
import { modes } from "../modes";

export function useEditorEndpoints(
  { initialDraft, connections = [] }: TaskEditorProps,
  definition: SyncForm,
  _scope: DataSyncScope,
  edit: (value: SyncForm) => void,
  _setError: (message: string) => void,
) {
  const { dataSources, dataSourcesLoading, dataSourcesError, loadDataSources } =
    useEditorDataSources(connections);
  const { registry, query } = useConnectors();
  const syncType: DataSyncType = definition.mode;
  const mode = modes[syncType];
  const sourceId = definition.source.datasourceId;
  const sinkId = definition.sink.datasourceId;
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
    (sourceDatasource?.database &&
    usesSchema(sourceType, source?.schemaTypes) &&
    !sourceDatasource.schema?.trim()
      ? "请在来源数据源中配置 Schema"
      : "") ||
    (sinkDatasource?.database &&
    usesSchema(sinkType, sink?.schemaTypes) &&
    !sinkDatasource.schema?.trim()
      ? "请在目标数据源中配置 Schema"
      : "");
  const changeSource = (id: string) => edit(selectDatasource(definition, "source", id));
  const changeSink = (id: string) => edit(selectDatasource(definition, "sink", id));

  return {
    source,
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
