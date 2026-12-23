package io.yak.ops.api.dto.dataquality;

import lombok.Data;

/** Create payload for a quality issue handling record. */
@Data
public class DataQualityIssueHandlingRequest {

    private String handlingType;
    private String feedbackType;
    private String content;
}
