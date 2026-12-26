package io.yak.ops.dao.entity;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Project-scoped quality tag definition. */
@Data
@TableName("t_yak_ops_quality_tag")
public class QualityTagPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private String tagName;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String color;
    private String createdBy;
    private Date createTime;
    private Date updateTime;
}
