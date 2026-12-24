package io.yak.ops.extract.master.command;

import io.yak.ops.common.enums.CommandType;

import java.util.List;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@NoArgsConstructor
@SuperBuilder(toBuilder = true)
@EqualsAndHashCode(callSuper = true)
public class BackfillWorkflowCommandParam extends AbstractCommandParam {

    private List<String> backfillTimeList;

    // ISO zoned times in execution order. Older requests only carry the legacy wall times.
    private List<String> zonedBackfillTimes;

    @Override
    public CommandType getCommandType() {
        return CommandType.COMPLEMENT_DATA;
    }
}
