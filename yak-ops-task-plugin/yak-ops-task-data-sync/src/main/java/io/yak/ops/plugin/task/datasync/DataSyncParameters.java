package io.yak.ops.plugin.task.datasync;

import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.AbstractParameters;
import io.yak.ops.plugin.task.api.parameters.resource.ResourceParametersHelper;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineValidator;
import io.yak.ops.plugin.task.datasync.pipeline.TableMapping;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.Data;

/**
 * The task parameter is the native Flink CDC pipeline YAML tree with Yak Ops
 * datasource references in the source and sink blocks. No second connector DTO.
 */
@Data
public class DataSyncParameters extends AbstractParameters {

    private String scope;

    private JsonNode definition;

    public void validate() {
        new PipelineValidator().validate(definition, scope);
    }

    /** Returns the validated source-to-sink routes used to associate table metrics. */
    public List<TableMapping> getTableMappings() {
        validate();
        return TableMapping.fromDefinition(definition);
    }

    @Override
    public boolean checkParameters() {
        try {
            validate();
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Override
    public ResourceParametersHelper getResources() {
        validate();
        ResourceParametersHelper resources = super.getResources();
        resources.put(ResourceType.DATASOURCE, PipelineValidator.datasourceId(definition.path("source")));
        resources.put(ResourceType.DATASOURCE, PipelineValidator.datasourceId(definition.path("sink")));
        return resources;
    }

}
