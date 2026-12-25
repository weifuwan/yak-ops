package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_rate_window")
public class DataServiceRateWindowPO {

    private Long apiKeyId;

    private Long windowMinute;

    private Integer requestCount;

    private Date updateTime;
}
