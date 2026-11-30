package io.yak.ops.extract.master.transportor;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Normalized source database position reported by a CDC SourceReader. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataSyncSourceOffset {

    private String sourceKey;

    private String offsetType;

    private String displayValue;

    /** Decimal integer encoded as a string to preserve precision across JSON and JavaScript. */
    private String positionValue;

    private String unit;
}
