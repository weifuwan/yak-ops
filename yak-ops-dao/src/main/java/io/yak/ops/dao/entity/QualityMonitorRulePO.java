package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Frozen rule definition belonging to a quality monitor. */
@Data
@TableName("t_yak_ops_quality_monitor_rule")
public class QualityMonitorRulePO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long monitorId;
    private Long templateId;
    private String templateCode;
    private String ruleName;
    private DataQualityRuleType ruleType;
    private DataQualityRuleScope ruleScope;
    private String qualityDimension;
    private String columnName;
    private DataQualityComparisonOperator comparisonOperator;
    private BigDecimal thresholdValue;
    private BigDecimal thresholdEnd;
    private String enumValuesJson;
    private String customSql;
    private Boolean enabled;
    private Integer sortOrder;
    private Date createTime;
    private Date updateTime;
}
