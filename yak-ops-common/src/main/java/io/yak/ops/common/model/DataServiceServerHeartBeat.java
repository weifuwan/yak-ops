package io.yak.ops.common.model;

import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@NoArgsConstructor
public class DataServiceServerHeartBeat extends BaseHeartBeat implements HeartBeat {

    private int rpcPort;
}
