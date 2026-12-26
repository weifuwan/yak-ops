package io.yak.ops.modeling.api.vo.derivedindicator;

import io.yak.ops.dao.entity.enums.DwTypeEnum;
import io.yak.ops.modeling.api.vo.ModelingBaseVO;
import io.yak.ops.modeling.api.vo.ReviewableAsset;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** Typed response model for DerivedIndicator. */
@Data
@EqualsAndHashCode(callSuper = true)
public class DerivedIndicatorVO extends ModelingBaseVO implements ReviewableAsset {
    private String reviewState;

    private String timePeriodId;
    private String modifierId;
    private String atomicId;
    private DwTypeEnum dwType;
    private String martId;
    private String subjectId;
    private String busTypeId;
    private String domainId;
    private String busProcessId;
    private String enShortName;
    private String enName;
    private String cnName;
    private String director;
    private String remark;
    private Boolean submit;
}
