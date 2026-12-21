package io.yak.ops.api.vo;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
public class DataQualityOverviewVO {

    private long monitorCount;
    private long enabledMonitorCount;
    private long disabledMonitorCount;
    private long monitorPassedCount;
    private long monitorNotPassedCount;
    private long monitorErrorCount;
    private long monitorNotRunCount;
    private long executionCount;
    private long activeExecutionCount;
    private long passedExecutionCount;
    private long notPassedExecutionCount;
    private long errorExecutionCount;
    private List<DataQualityExecutionVO> recentExecutions;
    private List<DataQualityExecutionVO> recentFailures;
    private List<TrendPoint> trend;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TrendPoint {

        private String day;
        private long passed;
        private long notPassed;
        private long error;
    }
}
