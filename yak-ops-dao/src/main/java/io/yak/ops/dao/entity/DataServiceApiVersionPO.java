package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_api_version")
public class DataServiceApiVersionPO {

    public static final String STATUS_PUBLISHED = "PUBLISHED";

    public static final String STATUS_OFFLINE = "OFFLINE";

    public static final String STATUS_ARCHIVED = "ARCHIVED";

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long apiId;

    private Long projectCode;

    private Integer versionNo;

    private String name;

    private String path;

    private Long dataSourceId;

    private String sqlText;

    private Integer maxRows;

    private Integer timeoutSeconds;

    private Boolean paginationEnabled;

    private String description;

    private String filterConfigJson;

    private String sourceType;

    private String sourceRef;

    private Long sourceRevisionId;

    private Integer sourceRevisionNo;

    private String status;

    private Date createTime;
}
