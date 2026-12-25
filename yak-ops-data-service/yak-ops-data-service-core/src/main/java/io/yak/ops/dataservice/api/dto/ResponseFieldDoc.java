package io.yak.ops.dataservice.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResponseFieldDoc {

    private String name;

    private String type;

    private Boolean nullable;

    private String description;

    private String example;
}
