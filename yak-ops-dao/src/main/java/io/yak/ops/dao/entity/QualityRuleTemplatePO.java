package io.yak.ops.dao.entity;

import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Project-scoped custom quality rule template. */
@Data
@TableName("t_yak_ops_quality_rule_template")
public class QualityRuleTemplatePO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private String templateCode;
    private String templateName;
    private String description;
    private DataQualityRuleType ruleType;
    private DataQualityRuleScope ruleScope;
    private String qualityDimension;
    private String parameterSchemaJson;
    private Boolean builtin;
    private Boolean enabled;
    private Integer sortOrder;
    private Long folderId;
    private String templateSql;
    private String setFlag;
    private String checkType;
    private String checkMethod;
    private String createdBy;
    private Date createTime;
    private Date updateTime;
}
