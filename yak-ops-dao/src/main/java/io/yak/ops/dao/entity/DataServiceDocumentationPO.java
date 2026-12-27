package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_documentation")
public class DataServiceDocumentationPO {

    @TableId(value = "api_id", type = IdType.INPUT)
    private Long apiId;

    private String sqlHash;

    private String parameterSchemaJson;

    private String responseSchemaJson;

    private Date updateTime;
}
