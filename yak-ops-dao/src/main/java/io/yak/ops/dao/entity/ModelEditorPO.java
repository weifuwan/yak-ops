package io.yak.ops.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("t_yak_ops_model_editor")
public class ModelEditorPO extends ModelingBasePO {
    private String reviewId;
    private Integer userId;
    private Integer membershipId;
}
