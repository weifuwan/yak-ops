package io.yak.ops.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
/**
 * 智能建模 - 业务分类
 */
@Data
@TableName(value = "t_yak_ops_business_type")
@EqualsAndHashCode(callSuper = true)
public class BusinessTypePO extends ModelingBasePO {

    /**
     * 业务名称
     */
    private String businessName;

    /**
     * 英文缩写
     */
    private String enShortName;

    /**
     * 父ID
     */
    private String parentId;

    /**
     * 备注
     */
    private String remark;
}
