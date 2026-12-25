package io.yak.ops.dataservice.api.vo;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class DataServiceIpAccessPolicyVO {

    private String mode;

    private List<DataServiceIpAccessRuleVO> rules = new ArrayList<>();
}
