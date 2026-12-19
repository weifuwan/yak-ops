package io.yak.ops.plugin.task.datasync;

import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.AbstractParameters;
import io.yak.ops.plugin.task.api.parameters.resource.ResourceParametersHelper;
import io.yak.ops.plugin.task.datasync.pipeline.PipelineValidator;
import io.yak.ops.plugin.task.datasync.mapping.TableMappingResolver;
import io.yak.ops.plugin.task.datasync.mapping.TableMapping;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.Data;

/**
 * The task parameter is the native Flink CDC pipeline definition tree with Yak Ops
 * datasource references in the source and sink blocks. No second connector DTO.
 */
@Data
public class DataSyncParameters extends AbstractParameters {

    private static final PipelineValidator VALIDATOR = new PipelineValidator();
    private static final TableMappingResolver TABLE_MAPPING_RESOLVER = new TableMappingResolver();

    private String scope;

    private JsonNode intent;

    private JsonNode definition;

    public void validate() {
        VALIDATOR.validate(definition, scope);
    }

    /** Extracts source-to-sink routes after the task configuration has passed validation. */
    public List<TableMapping> getTableMappings() {
        return TABLE_MAPPING_RESOLVER.resolve(definition);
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
        if (definition == null || !definition.isObject()) {
            throw new IllegalArgumentException("definition: object required");
        }
        ResourceParametersHelper resources = super.getResources();
        resources.put(ResourceType.DATASOURCE, PipelineValidator.datasourceId(definition.path("source")));
        resources.put(ResourceType.DATASOURCE, PipelineValidator.datasourceId(definition.path("sink")));
        return resources;
    }

}
