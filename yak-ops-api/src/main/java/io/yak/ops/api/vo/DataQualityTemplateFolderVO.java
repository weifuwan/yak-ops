package io.yak.ops.api.vo;

import java.util.Date;

import lombok.Data;

@Data
public class DataQualityTemplateFolderVO {

    private Long id;
    private Long parentId;
    private String folderName;
    private Integer sortOrder;
    private String createdBy;
    private Date createTime;
    private Date updateTime;
}
