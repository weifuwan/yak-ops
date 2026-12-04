package io.yak.ops.api.dto.datasync;

import java.util.List;

import lombok.Data;

@Data
public class DataSyncBatchDeleteRequest {

    private List<Long> taskCodes;
}
