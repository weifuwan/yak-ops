package io.yak.ops.dataservice.api.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DataServiceVersionDiffVO {

    private String field;

    private String label;

    private String left;

    private String right;

    private boolean changed;
}
