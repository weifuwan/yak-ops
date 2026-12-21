package io.yak.ops.dao.entity;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Project-scoped folder for custom quality rule templates. */
@Data
@TableName("t_yak_ops_quality_template_folder")
public class QualityTemplateFolderPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private Long parentId;
    private String folderName;
    private Integer sortOrder;
    private String createdBy;
    private Date createTime;
    private Date updateTime;
}
