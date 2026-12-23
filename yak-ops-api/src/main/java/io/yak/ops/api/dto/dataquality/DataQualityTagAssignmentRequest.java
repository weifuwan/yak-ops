package io.yak.ops.api.dto.dataquality;

import java.util.List;

import lombok.Data;

/** Adds or removes quality tags for rules or monitors in one project. */
@Data
public class DataQualityTagAssignmentRequest {

    private List<Long> ids;
    private List<Long> addTagIds;
    private List<Long> removeTagIds;
}
