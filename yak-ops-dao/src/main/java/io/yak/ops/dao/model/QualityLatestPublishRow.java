package io.yak.ops.dao.model;

import lombok.Data;

/** Latest successful publish identity for a dimension table. */
@Data
public class QualityLatestPublishRow {

    private String dimensionTableId;
    private String publishId;
}
