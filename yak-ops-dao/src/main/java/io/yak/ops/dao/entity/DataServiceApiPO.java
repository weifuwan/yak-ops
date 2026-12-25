package io.yak.ops.dao.entity;

import java.util.Date;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("t_yak_ops_data_service_api")
public class DataServiceApiPO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long projectCode;

    private String name;

    private String path;

    private Long dataSourceId;

    private String sqlText;

    private Integer maxRows;

    private Integer timeoutSeconds;

    private Boolean paginationEnabled;

    private Boolean enabled;

    private String authMode;

    private Boolean cacheEnabled;

    private Integer cacheTtlSeconds;

    private Integer cacheMaxEntries;

    private Boolean circuitBreakerEnabled;

    private Integer circuitFailureThreshold;

    private Integer circuitRecoverySeconds;

    private Long runtimeGeneration;

    private Long publishedVersionId;

    private Integer publishedVersionNo;

    private Boolean draftDirty;

    private String description;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String filterConfigJson;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String directory;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String tags;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String owner;

    private String visibility;

    private String sourceType;

    private String sourceRef;

    private Long sourceRevisionId;

    private Integer sourceRevisionNo;

    private Date createTime;

    private Date updateTime;
}
