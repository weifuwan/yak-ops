package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityCompareMode;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Standalone quality rule attached to one published modeling table and optional field. */
@Data
@TableName("t_yak_ops_quality_rule")
public class QualityRulePO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private String dimensionTableId;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String fieldName;
    private String ruleName;
    private String templateCode;
    private String templateName;
    private DataQualityRuleScope ruleScope;
    private DataQualityQualityDimension qualityDimension;
    private DataQualitySeverity severity;
    private DataQualityCompareMode compareMode;
    private Integer baselineDays;
    private String thresholdsJson;
    private String thresholdSummary;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String paramsJson;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String description;
    private Boolean enabled;
    private String configSource;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String ownerName;
    private String createdBy;
    private String updatedBy;
    private Date createTime;
    private Date updateTime;
}
