package io.yak.ops.api.vo;

import lombok.Data;

@Data
public class DataQualityTableFieldVO {

    private String fieldId;
    private String fieldName;
    private String cnName;
    private String dataType;
    private Integer length;
    private Integer precision;
    private Integer scale;
    private Boolean canNull;
    private Boolean primaryFlag;
    private String remark;
    private Integer ordinal;
}
