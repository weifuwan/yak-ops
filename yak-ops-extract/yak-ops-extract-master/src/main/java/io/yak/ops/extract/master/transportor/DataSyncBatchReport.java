package io.yak.ops.extract.master.transportor;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Versioned bounded-execution progress report persisted with the existing execution snapshot. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataSyncBatchReport {

    private Integer version;

    private String observedAt;

    private List<TableResult> tables;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TableResult {

        private Integer mappingIndex;

        private String step;

        private String status;

        private Integer progressPercent;

        private String progressUnit;

        private Long readRows;

        private Long committedRows;

        private Long plannedSplits;

        private Long completedSplits;

        private String failureCode;
    }
}
