import { Tabs, TabsList, TabsPanel, TabsTab } from "@yak-ops/yak-ui";
import { type PipelineDefinition } from "@/service/data-sync/native-pipeline";
import { ConnectorParameterEditor } from "./connector/connector-parameter-editor";

type EndpointTab = "source" | "sink";
type Endpoint = "source" | "sink";

export function AdvancedParameters({
  definition,
  sourceDbType,
  sinkDbType,
  endpointTab,
  onEndpointTabChange,
  onChange,
  onReset,
}: {
  definition: PipelineDefinition;
  sourceDbType: string;
  sinkDbType: string;
  endpointTab: EndpointTab;
  onEndpointTabChange: (value: EndpointTab) => void;
  onChange: (endpoint: Endpoint, key: string, value: unknown, defaultValue: unknown) => void;
  onReset: (endpoint: Endpoint, key: string) => void;
}) {
  return (
    <div className="pt-4">
      <Tabs value={endpointTab} onValueChange={(next) => onEndpointTabChange(next as EndpointTab)}>
        <TabsList>
          <TabsTab value="source">来源参数</TabsTab>
          <TabsTab value="sink">目标参数</TabsTab>
        </TabsList>

        <TabsPanel value="source" className="pt-3">
          <ConnectorParameterEditor
            endpoint="source"
            direction="SOURCE"
            dbType={sourceDbType}
            connectorType={definition.source.type}
            values={definition.source}
            onChange={onChange}
            onReset={onReset}
          />
        </TabsPanel>

        <TabsPanel value="sink" className="pt-3">
          <ConnectorParameterEditor
            endpoint="sink"
            direction="SINK"
            dbType={sinkDbType}
            connectorType={definition.sink.type}
            values={definition.sink}
            onChange={onChange}
            onReset={onReset}
          />
        </TabsPanel>
      </Tabs>
    </div>
  );
}
