package io.yak.ops.api.dto.dataquality;

import lombok.Data;

/** Data quality template folder create/update payload. */
@Data
public class DataQualityTemplateFolderRequest {

    private String folderName;
    private Long parentId;
    private Integer sortOrder;
}
