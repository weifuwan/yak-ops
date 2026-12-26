package io.yak.ops.extract.dataservice.request;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.Data;

@Data
public class DataServiceQueryData {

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
}
