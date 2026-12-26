package io.yak.ops.dataservice.api.vo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.Data;

@Data
public class DataServiceQueryResponse {

    private List<String> columns = new ArrayList<>();

    private Map<String, String> columnTypes = new LinkedHashMap<>();

    private List<Map<String, Object>> rows = new ArrayList<>();

    private boolean truncated;

    private int rowCount;

    private long durationMs;

    private Integer totalNum;

    private boolean totalNumCapped;

    private Integer pageNum;

    private Integer pageSize;

    private String requestId;

    public DataServiceQueryResponse copyWithDuration(long duration) {
        DataServiceQueryResponse copy = new DataServiceQueryResponse();
        copy.setColumns(new ArrayList<>(columns));
        copy.setColumnTypes(new LinkedHashMap<>(columnTypes));
        copy.setRows(new ArrayList<>(rows));
        copy.setTruncated(truncated);
        copy.setRowCount(rowCount);
        copy.setDurationMs(duration);
        copy.setTotalNum(totalNum);
        copy.setTotalNumCapped(totalNumCapped);
        copy.setPageNum(pageNum);
        copy.setPageSize(pageSize);
        copy.setRequestId(requestId);
        return copy;
    }

    public static Map<String, Object> emptyRow() {
        return new LinkedHashMap<>();
    }
}
