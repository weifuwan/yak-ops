package io.yak.ops.dataservice.api.dto;

import lombok.Data;

@Data
public class DataServiceMaskPolicyRequest {

    private String name;

    private String maskType;

    private String pattern;

    private String replacement;

    private String description;

    private Boolean enabled;
}
