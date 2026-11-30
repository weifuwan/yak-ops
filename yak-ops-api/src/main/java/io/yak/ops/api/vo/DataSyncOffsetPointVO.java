package io.yak.ops.api.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class DataSyncOffsetPointVO {

    private String sourceKey;
    private String offsetType;
    private String displayValue;
    private String positionValue;
    private String positionDelta;
    private String unit;
    private Long sequence;
    private Long collectedAt;
}
