package io.yak.ops.api.vo;

import java.util.Date;

import lombok.Data;

@Data
public class DataQualityTagVO {

    private Long id;
    private String tagName;
    private String color;
    private Date createTime;
}
