package io.yak.ops.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("t_yak_ops_model_review")
public class ModelReviewPO extends ModelingBasePO {
    private String assetType;
    private String assetId;
    private Integer ownerId;
    private String reviewState;
    private String revision;
    private Integer requesterId;
    private Integer reviewerId;
    private String reviewNote;
    private Integer targetSource;
    private String targetDatabase;
    private String targetModel;
    private Integer targetReplicas;
    private Integer approvedVersion;
    private String assetName;
}
