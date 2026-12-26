package io.yak.ops.extract.master.transportor;

import java.io.Serializable;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Master acknowledgement for a data quality report. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataQualityReportAck implements Serializable {

    private static final long serialVersionUID = 1L;

    private boolean accepted;
    /** ACCEPTED, DUPLICATE, FINAL_ALREADY_ACCEPTED or REJECTED. */
    private String result;
    private String message;

    public static DataQualityReportAck accepted(String result) {
        return DataQualityReportAck.builder()
                .accepted(true)
                .result(result)
                .build();
    }

    public static DataQualityReportAck rejected(String message) {
        return DataQualityReportAck.builder()
                .accepted(false)
                .result("REJECTED")
                .message(message)
                .build();
    }
}
