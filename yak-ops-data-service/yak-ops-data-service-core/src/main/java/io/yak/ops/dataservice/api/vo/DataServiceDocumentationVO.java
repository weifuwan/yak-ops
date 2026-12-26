package io.yak.ops.dataservice.api.vo;

import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.dto.ParameterDoc;
import io.yak.ops.dataservice.api.dto.ResponseFieldDoc;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceDocumentationVO {

    private Long apiId;

    private String name;

    private String runtimePath;

    private String authMode;

    private String description;

    private boolean documented;

    private boolean schemaStale;

    private List<ParameterDoc> parameters = new ArrayList<>();

    private List<ResponseFieldDoc> responseFields = new ArrayList<>();

    private DataServiceFilterConfig filterConfig;

    private Date updateTime;
}
