package io.yak.ops.dao.entity;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_yak_ops_data_sync_offset_point")
public class DataSyncOffsetPoint implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String executionId;

    private String sourceKey;

    private Long sequence;

    private Long collectedAt;

    private String offsetType;

    private String displayValue;

    private BigDecimal positionValue;

    private String positionUnit;

    private Date createTime;
}
