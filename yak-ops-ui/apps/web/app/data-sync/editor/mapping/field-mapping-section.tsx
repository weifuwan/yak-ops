import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Button, Input } from "@yak-ops/yak-ui";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { listColumns, pageTables } from "../connectors/catalog/catalog";
import {
  type DirectFieldMapping,
  mappedSourcePrimaryKeys,
  readDirectProjection,
  sameNameFieldMappings,
} from "@/service/data-sync/field-mapping";
import {
  selectedColumns,
  changeColumns,
  changeTransform,
  targetTableName,
  transformValue,
  type SyncForm,
  type PipelineTable,
} from "@/service/data-sync/sync-form";
import { ContentField, ContentSection } from "../layout/content-layout";
import { FieldMappingCanvas } from "./field-mapping-canvas";

interface Props {
  definition: SyncForm;
  source: PipelineTable & { primaryKeys?: string[] };
  targetDatabase: string;
  targetSchema?: string;
  onChange: (definition: SyncForm) => void;
}

export function FieldMappingSection({
  definition,
  source,
  targetDatabase,
  targetSchema,
  onChange,
}: Props) {
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const [mappingError, setMappingError] = useState("");

  const sourceDataSourceId = definition.source.datasourceId;
  const targetDataSourceId = definition.sink.datasourceId;
  const targetCatalogDatabase = targetDatabase;
  const targetCatalogSchema = targetSchema;
  const targetTable = targetTableName(definition, source);
  const ready = Boolean(
    sourceDataSourceId &&
    targetDataSourceId &&
    source.database &&
    source.table &&
    targetDatabase &&
    targetTable,
  );

  const sourceColumnsQuery = useQuery({
    queryKey: [
      "data-sync-field-mapping-source",
      currentUser?.id,
      currentWorkspace?.id,
      sourceDataSourceId,
      source.database,
      source.schema,
      source.table,
    ],
    queryFn: ({ signal }) => listColumns(sourceDataSourceId, source, signal),
    enabled: ready,
    retry: false,
  });

  const targetTableQuery = useQuery({
    queryKey: [
      "data-sync-field-mapping-target-table",
      currentUser?.id,
      currentWorkspace?.id,
      targetDataSourceId,
      targetCatalogDatabase,
      targetCatalogSchema,
      targetTable,
    ],
    queryFn: ({ signal }) =>
      pageTables(
        targetDataSourceId,
        {
          database: targetCatalogDatabase,
          schema: targetCatalogSchema,
          keyword: targetTable,
          pageNo: 1,
          pageSize: 100,
        },
        signal,
      ),
    enabled: ready,
    retry: false,
  });

  const targetExists = Boolean(
    targetTableQuery.data?.items.some((table) => table.name === targetTable),
  );

  const targetColumnsQuery = useQuery({
    queryKey: [
      "data-sync-field-mapping-target-columns",
      currentUser?.id,
      currentWorkspace?.id,
      targetDataSourceId,
      targetCatalogDatabase,
      targetCatalogSchema,
      targetTable,
    ],
    queryFn: ({ signal }) =>
      listColumns(
        targetDataSourceId,
        {
          database: targetCatalogDatabase,
          schema: targetCatalogSchema,
          table: targetTable,
        },
        signal,
      ),
    enabled: ready && targetTableQuery.isSuccess && targetExists,
    retry: false,
  });

  const sourceColumns = sourceColumnsQuery.data ?? [];
  const targetColumns = targetExists ? targetColumnsQuery.data : undefined;
  const projection = transformValue(definition, source, "projection");
  const direct = useMemo(() => readDirectProjection(projection), [projection]);

  const chosen = selectedColumns(definition, source);
  const fields = useMemo(() => {
    if (chosen) return [...chosen];
    if (!direct) return undefined;
    if (direct.all) return sameNameFieldMappings(sourceColumns);
    return direct.fields;
  }, [chosen, direct, sourceColumns]);

  const inheritedPrimaryKeys = source.primaryKeys ?? [];
  const mappedPrimaryKeys = fields ? mappedSourcePrimaryKeys(fields, sourceColumns) : undefined;
  const primaryKeyOverride = transformValue(definition, source, "primary-keys");

  const loading =
    ready &&
    (sourceColumnsQuery.isPending ||
      targetTableQuery.isPending ||
      (targetExists && targetColumnsQuery.isPending));
  const metadataError =
    sourceColumnsQuery.isError ||
    targetTableQuery.isError ||
    (targetExists && targetColumnsQuery.isError);
  const disabled = !ready || loading || metadataError;

  const setFields = (nextFields: DirectFieldMapping[]) => {
    setMappingError("");
    onChange(changeColumns(definition, source, nextFields));
  };

  const replaceWithSameName = () => {
    const next = sameNameFieldMappings(sourceColumns, targetExists ? targetColumns : undefined);
    if (!next.length) {
      setMappingError("来源表与去向表没有可同名映射的字段");
      return;
    }
    setFields(next);
  };

  const retry = () => {
    void sourceColumnsQuery.refetch();
    void targetTableQuery.refetch();
    if (targetExists) void targetColumnsQuery.refetch();
  };

  return (
    <ContentSection id="field-mapping" title="去向字段映射">
      {!ready ? (
        <Alert>请先选择来源表并配置去向表</Alert>
      ) : metadataError ? (
        <Alert>
          字段元数据加载失败
          <Button variant="secondary" size="sm" onClick={retry}>
            重试
          </Button>
        </Alert>
      ) : loading ? (
        <div className="flex min-h-40 items-center justify-center text-xs text-[var(--yak-components-muted-text)]">
          正在加载字段...
        </div>
      ) : (
        <>
          {targetSchema ? (
            <div className="mb-2 text-xs text-[var(--yak-components-muted-text)]">
              目标位置：{targetCatalogDatabase}.{targetSchema}.{targetTable || "表名"}
            </div>
          ) : null}
          <ContentField label="目标同步主键">
            <Input
              size="small"
              variant="outlined"
              value={primaryKeyOverride}
              placeholder={mappedPrimaryKeys?.join(",") || inheritedPrimaryKeys.join(",") || "可选"}
              onChange={(event) =>
                onChange(changeTransform(definition, source, "primary-keys", event.target.value))
              }
            />
          </ContentField>

          {direct && fields ? (
            <FieldMappingCanvas
              fields={fields}
              sourceColumns={sourceColumns}
              targetColumns={targetColumns}
              disabled={disabled}
              onChange={setFields}
            />
          ) : (
            <>
              <div className="flex items-center gap-2">
                <Button
                  size="sm"
                  variant="primary"
                  isDisabled={!sourceColumns.length}
                  onClick={replaceWithSameName}
                >
                  同名映射
                </Button>
              </div>
              <ContentField label="Projection" wide>
                <Input
                  size="small"
                  variant="outlined"
                  value={projection}
                  onChange={(event) =>
                    onChange(changeTransform(definition, source, "projection", event.target.value))
                  }
                />
              </ContentField>
            </>
          )}

          {mappingError ? <Alert>{mappingError}</Alert> : null}
        </>
      )}
    </ContentSection>
  );
}
