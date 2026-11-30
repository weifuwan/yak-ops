package io.yak.ops.api.vo;

import java.util.List;

import lombok.Builder;
import lombok.Data;

/** Connector capabilities available in the current Yak Ops runtime. */
@Data
@Builder
public class DataSyncCapabilitiesVO {

    private List<String> realtimeSourceTypes;
    private List<String> offlineSourceTypes;
    private List<String> sinkTypes;
}
