package io.yak.ops.dataservice.execution;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DataServicePagination {

    private int pageNum;

    private int pageSize;

    private boolean returnTotalNum;

    private long offset;
}