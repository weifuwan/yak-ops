package io.yak.ops.dao.entity;

import java.io.Serializable;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

/** Association between a quality rule and a quality tag. */
@Data
@TableName("t_yak_ops_quality_rule_tag")
public class QualityRuleTagPO implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long projectCode;
    private Long ruleId;
    private Long tagId;
    private Date createTime;
}
