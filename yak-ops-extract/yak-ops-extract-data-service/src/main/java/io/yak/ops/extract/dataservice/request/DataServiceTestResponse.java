package io.yak.ops.extract.dataservice.request;

import lombok.Data;

@Data
public class DataServiceTestResponse {

    private boolean success;

    private String message;

    private DataServiceQueryData data;
}
