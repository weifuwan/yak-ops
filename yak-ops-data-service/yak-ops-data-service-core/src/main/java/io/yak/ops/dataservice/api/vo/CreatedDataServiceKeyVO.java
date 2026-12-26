package io.yak.ops.dataservice.api.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreatedDataServiceKeyVO {

    private DataServiceKeyVO key;

    private String secret;
}
