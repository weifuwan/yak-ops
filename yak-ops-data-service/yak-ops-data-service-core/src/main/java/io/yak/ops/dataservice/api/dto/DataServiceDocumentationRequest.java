package io.yak.ops.dataservice.api.dto;

import java.util.List;

import lombok.Data;

@Data
public class DataServiceDocumentationRequest {

    private List<ParameterDoc> parameters;

    private List<ResponseFieldDoc> responseFields;
}
