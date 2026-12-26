package io.yak.ops.modeling.application.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionDorisPublishPO;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.DimensionTablePO;
import io.yak.ops.dao.entity.VersionManagementPO;
import io.yak.ops.dao.entity.ModelReviewPO;
import io.yak.ops.dao.repository.modeling.ModelReviewDao;
import io.yak.ops.dao.entity.enums.DimensionTableTypeEnum;
import io.yak.ops.dao.entity.enums.DorisDataModelEnum;
import io.yak.ops.dao.entity.enums.DorisPublishModeEnum;
import io.yak.ops.dao.entity.enums.DorisPublishStatusEnum;
import io.yak.ops.dao.repository.modeling.DimensionDorisPublishDao;
import io.yak.ops.dao.repository.modeling.DimensionTableDao;
import io.yak.ops.dao.repository.modeling.DimensionTableFieldDao;
import io.yak.ops.dao.repository.modeling.VersionManagementDao;
import io.yak.ops.modeling.api.dto.dimension.DimensionDorisPublishDTO;
import io.yak.ops.modeling.api.vo.dimension.DimensionDorisFieldTypeOptionVO;
import io.yak.ops.modeling.api.vo.dimension.DimensionDorisPublishVO;
import io.yak.ops.modeling.application.service.DimensionDorisService;
import io.yak.ops.modeling.ddl.doris.SchemaVerificationException;
import io.yak.ops.modeling.ddl.doris.model.DorisOptions;
import io.yak.ops.modeling.ddl.doris.model.DorisTableModel;
import io.yak.ops.modeling.ddl.doris.model.ReplicationPlan;
import io.yak.ops.modeling.ddl.api.DdlEngine;
import io.yak.ops.modeling.ddl.api.DdlSessionFactory;
import io.yak.ops.modeling.ddl.session.DdlConnectionInfo;
import io.yak.ops.modeling.ddl.model.DdlDataType;
import io.yak.ops.modeling.ddl.model.DdlFieldTypeOption;
import io.yak.ops.modeling.ddl.model.DdlPublishMode;
import io.yak.ops.modeling.ddl.session.DdlSession;
import io.yak.ops.modeling.ddl.model.DdlColumnDefinition;
import io.yak.ops.modeling.ddl.model.DdlPlan;
import io.yak.ops.modeling.ddl.model.DdlTableDefinition;
import io.yak.ops.modeling.ddl.model.DdlRequest;
import io.yak.ops.spi.enums.DbType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

/** Coordinates dimension-model business state with the isolated Doris DDL capability. */
@Service
public class DimensionDorisServiceImpl implements DimensionDorisService {

    private static final Logger log = LoggerFactory.getLogger(DimensionDorisServiceImpl.class);
    private static final String VERSION_TYPE = "DIMENSION_TABLE";

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private DimensionTableDao dimensionTableDao;

    @Resource
    private DimensionTableFieldDao dimensionTableFieldDao;

    @Resource
    private DimensionDorisPublishDao dimensionDorisPublishDao;

    @Resource
    private VersionManagementDao versionManagementDao;

    @Resource
    private ModelReviewDao modelReviewDao;

    @Resource
    private DdlEngine ddlEngine;

    @Resource
    private DdlSessionFactory sessionFactory;

    @Resource
    private DimensionDorisPublishRecordService publishRecordService;

    @Override
    public List<DimensionDorisFieldTypeOptionVO> getFieldTypeOptions() {
        return ddlEngine.getFieldTypeOptions(DbType.DORIS.name()).stream()
                .map(this::toFieldTypeOptionVO)
                .collect(Collectors.toList());
    }

    @Override
    public DimensionDorisPublishVO preview(
            String tableId, DimensionDorisPublishDTO dto, DataSource datasource) {
        validatePublishRequest(dto);
        validateDatasource(datasource);

        DimensionTablePO table = requirePhysicalTable(tableId);
        if (dto.getReviewRevision() != null) {
            ModelReviewPO review = modelReviewDao.queryOne(new QueryWrapper<ModelReviewPO>()
                    .eq("asset_id", tableId).eq("asset_type", "TABLE").eq("review_state", "PENDING"));
            if (review == null || !dto.getReviewRevision().equals(review.getRevision())) {
                throw new IllegalArgumentException("待审版本已变化，请刷新");
            }
        } else {
            requireSubmitted(table);
        }
        List<DimensionTableFieldPO> fields = listFields(tableId);
        try (DdlSession context = openSession(datasource)) {
            String database = context.getDatabase();
            DdlRequest request = buildDdlRequest(table, fields, dto, database);
            DdlPlan plan = ddlEngine.plan(context, request);
            DimensionDorisPublishVO vo = new DimensionDorisPublishVO();
            vo.setTableId(tableId);
            if (dto.getReviewRevision() == null) {
                VersionManagementPO current = latestVersion(tableId);
                vo.setVersionNumber(current == null ? null : current.getVersionNumber());
            }
            vo.setDatasourceId(datasource.getId());
            vo.setDatasourceName(datasource.getName());
            vo.setTargetDatabase(database);
            vo.setTargetTable(table.getTableName());
            vo.setTableModel(dto.getTableModel());
            vo.setPublishMode(toPublishMode(plan));
            vo.setPublishRemark(StringUtils.trimToNull(dto.getPublishRemark()));
            vo.setDdlContent(plan.getDdlContent());
            vo.setDdlHash(sha256(plan.getDdlContent()));
            vo.setNoChanges(plan.isNoChanges());
            ReplicationPlan replication = plan.getDetails(ReplicationPlan.class);
            vo.setReplicationNum(replication == null ? null : replication.getReplicationNum());
            vo.setAvailableBackendCount(replication == null ? null : replication.getAvailableBackendCount());
            vo.setReplicationAuto(replication != null && replication.isAutomatic());
            vo.setReplicationWarning(replication == null ? null : replication.getWarning());
            vo.setTargetTableExists(plan.isTargetTableExists());
            vo.setAddedColumns(plan.getAddedColumns());
            vo.setDroppedColumns(plan.getDroppedColumns());
            vo.setRequiresConfirmation(plan.isRequiresConfirmation());
            vo.setSchemaDrift(plan.isSchemaDrift());
            return vo;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "连接 Doris 生成 DDL 预览失败: " + errorMessage(ex), ex);
        }
    }

    @Override
    public DimensionDorisPublishVO publish(
            String tableId, DimensionDorisPublishDTO dto, DataSource datasource, String operator) {
        validatePublishRequest(dto);
        validateDatasource(datasource);

        DimensionTablePO table = requirePhysicalTable(tableId);
        requireSubmitted(table);
        VersionManagementPO version = latestVersion(tableId);
        List<DimensionTableFieldPO> fields = listFields(tableId);
        String database = null;
        String currentOperator = StringUtils.defaultIfBlank(operator, "sys");
        long startedMillis = System.currentTimeMillis();
        Date startedAt = null;
        DimensionDorisPublishPO publish = null;

        try (DdlSession context = openSession(datasource)) {
            database = context.getDatabase();
            if (dto.getApprovedDatabase() != null && !dto.getApprovedDatabase().equals(database)) {
                throw new IllegalArgumentException("目标数据库与审核时不一致");
            }
            if (dto.getVersionNumber() != null
                    && (version == null || !dto.getVersionNumber().equals(version.getVersionNumber()))) {
                throw new IllegalArgumentException("版本已更新，请重新预览");
            }
            DdlRequest request = buildDdlRequest(table, fields, dto, database);
            DdlPlan plan = ddlEngine.plan(context, request);
            DdlPublishMode publishMode = effectivePublishMode(plan);
            if (dto.getVersionNumber() != null
                    && !StringUtils.equalsIgnoreCase(dto.getConfirmedDdlHash(), sha256(plan.getDdlContent()))) {
                throw new IllegalArgumentException("发布计划已更新，请重新预览");
            }
            if (plan.isRequiresConfirmation()) {
                boolean legacyConfirmed = publishMode == DdlPublishMode.DROP_RECREATE
                        ? Boolean.TRUE.equals(dto.getConfirmDrop())
                        : Boolean.TRUE.equals(dto.getConfirmDropColumns());
                if (!Boolean.TRUE.equals(dto.getConfirmDestructive()) && !legacyConfirmed) {
                    throw new IllegalArgumentException("本次变更会删除数据，请确认后发布");
                }
                if (!StringUtils.equalsIgnoreCase(dto.getConfirmedDdlHash(), sha256(plan.getDdlContent()))) {
                    throw new IllegalArgumentException("物理结构已变化，请刷新预览后重新确认");
                }
            }
            DimensionDorisPublishPO pending = createPublishRecord(
                    table, version, datasource, dto, plan, publishMode, database, currentOperator);
            startedAt = new Date();
            publish = publishRecordService.createRunning(tableId, pending, startedAt);

            try {
                log.info(
                        "Doris publish started: publishId={}, tableId={}, datasourceId={}, database={}, table={}, mode={}, model={}, ddlStatements={}",
                        publish.getId(), tableId, datasource.getId(), database, table.getTableName(),
                        publishMode, dto.getTableModel(), plan.getStatements().size());
                String physicalSchema = ddlEngine.execute(context, request, plan, publish.getId());
                publishRecordService.updatePhysicalSchema(
                        publish.getId(), physicalSchema, currentOperator);
                publish.setPhysicalSchema(physicalSchema);
                Date finishedAt = new Date();
                long duration = System.currentTimeMillis() - startedMillis;
                publishRecordService.updateStatus(
                        publish.getId(), DorisPublishStatusEnum.SUCCESS, null,
                        startedAt, finishedAt, duration, currentOperator);
                publish.setStatus(DorisPublishStatusEnum.SUCCESS);
                publish.setFinishedAt(finishedAt);
                publish.setExecutionDurationMs(duration);
                log.info(
                        "Doris publish completed: publishId={}, tableId={}, datasourceId={}, database={}, table={}, mode={}, model={}, durationMs={}, noChanges={}",
                        publish.getId(), tableId, datasource.getId(), database, table.getTableName(),
                        publishMode, dto.getTableModel(), duration, plan.isNoChanges());
            } catch (Exception ex) {
                Date finishedAt = new Date();
                long duration = System.currentTimeMillis() - startedMillis;
                boolean verificationFailed = ex instanceof SchemaVerificationException;
                DorisPublishStatusEnum failureStatus = verificationFailed
                        ? DorisPublishStatusEnum.VERIFY_FAILED
                        : DorisPublishStatusEnum.FAILED;
                if (verificationFailed) {
                    String physicalSchema =
                            ((SchemaVerificationException) ex).getPhysicalSchema();
                    if (StringUtils.isNotBlank(physicalSchema)) {
                        try {
                            publishRecordService.updatePhysicalSchema(
                                    publish.getId(), physicalSchema, currentOperator);
                            publish.setPhysicalSchema(physicalSchema);
                        } catch (Exception persistenceException) {
                            ex.addSuppressed(persistenceException);
                            log.error(
                                    "Failed to persist observed Doris schema after verification failure: publishId={}",
                                    publish.getId(), persistenceException);
                        }
                    }
                }
                String message = errorMessage(ex);
                publishRecordService.updateStatus(
                        publish.getId(), failureStatus, message,
                        startedAt, finishedAt, duration, currentOperator);
                publish.setStatus(failureStatus);
                publish.setErrorMessage(StringUtils.left(message, 4000));
                publish.setFinishedAt(finishedAt);
                publish.setExecutionDurationMs(duration);
                log.error(
                        "Doris publish {}: publishId={}, tableId={}, datasourceId={}, database={}, table={}, mode={}, model={}, durationMs={}",
                        verificationFailed ? "verification failed after DDL execution" : "DDL execution failed",
                        publish.getId(), tableId, datasource.getId(), database, table.getTableName(),
                        publishMode, dto.getTableModel(), duration, ex);
            }
        } catch (Exception ex) {
            if (publish == null) {
                if (!(ex instanceof IllegalArgumentException)) {
                    log.error(
                            "Doris publish planning failed: tableId={}, datasourceId={}, database={}, table={}, mode={}, model={}",
                            tableId, datasource.getId(), database, table.getTableName(),
                            dto.getPublishMode(), dto.getTableModel(), ex);
                }
                if (ex instanceof IllegalArgumentException) {
                    throw (IllegalArgumentException) ex;
                }
                throw new IllegalArgumentException("Doris 发布失败: " + errorMessage(ex), ex);
            }

            if (publish.getStatus() == DorisPublishStatusEnum.PENDING
                    || publish.getStatus() == DorisPublishStatusEnum.RUNNING) {
                markPublishFailed(
                        publish, startedAt, startedMillis, currentOperator, ex);
            } else {
                log.warn(
                        "Doris connection cleanup failed after publish reached terminal state: publishId={}, status={}",
                        publish.getId(), publish.getStatus(), ex);
            }
        }

        DimensionDorisPublishPO saved = dimensionDorisPublishDao.queryById(publish.getId());
        return toPublishVO(saved == null ? publish : saved);
    }

    @Override
    public DimensionDorisPublishVO reverify(
            String tableId, String publishId, DataSource datasource, String operator) {
        DimensionDorisPublishPO publish = dimensionDorisPublishDao.queryById(publishId);
        if (publish == null || !StringUtils.equals(tableId, publish.getTableId())) {
            throw new IllegalArgumentException("Doris 发布记录不存在");
        }
        if (publish.getStatus() != DorisPublishStatusEnum.VERIFY_FAILED) {
            throw new IllegalArgumentException("只有校验未通过的记录可以重新校验");
        }
        validateDatasource(datasource);
        if (publish.getDatasourceId() == null || !publish.getDatasourceId().equals(datasource.getId())) {
            throw new IllegalArgumentException("发布记录与 Doris 数据源不匹配");
        }

        DimensionTablePO table = requirePhysicalTable(tableId);
        requireSubmitted(table);
        DimensionDorisPublishDTO dto = new DimensionDorisPublishDTO();
        dto.setDatasourceId(datasource.getId());
        DorisDataModelEnum tableModel = publish.getTableModel() == null
                ? inferPreviousTableModel(publish)
                : publish.getTableModel();
        dto.setTableModel(tableModel);
        dto.setPublishRemark(publish.getPublishRemark());
        String currentOperator = StringUtils.defaultIfBlank(operator, "sys");

        try (DdlSession context = openSession(datasource)) {
            if (!StringUtils.equals(publish.getTargetDatabase(), context.getDatabase())) {
                throw new IllegalArgumentException("发布记录的目标数据库与当前数据源不一致");
            }
            DdlRequest request = buildDdlRequest(
                    table, listFields(tableId), dto, context.getDatabase());
            DdlPlan plan = ddlEngine.plan(context, request);
            if (!plan.isNoChanges() || plan.isRequiresConfirmation()) {
                if (StringUtils.isNotBlank(plan.getPhysicalSchema())) {
                    publishRecordService.updatePhysicalSchema(
                            publishId, plan.getPhysicalSchema(), currentOperator);
                }
                publishRecordService.updateStatus(
                        publishId,
                        DorisPublishStatusEnum.VERIFY_FAILED,
                        "物理结构仍有差异，未执行 DDL。",
                        null,
                        new Date(),
                        null,
                        currentOperator);
                return toPublishVO(dimensionDorisPublishDao.queryById(publishId));
            }

            String physicalSchema = ddlEngine.execute(context, request, plan, publishId);
            publishRecordService.updatePhysicalSchema(publishId, physicalSchema, currentOperator);
            publishRecordService.updateStatus(
                    publishId, DorisPublishStatusEnum.SUCCESS, null,
                    null, new Date(), null, currentOperator);
        } catch (Exception ex) {
            String physicalSchema = ex instanceof SchemaVerificationException
                    ? ((SchemaVerificationException) ex).getPhysicalSchema()
                    : null;
            if (StringUtils.isNotBlank(physicalSchema)) {
                publishRecordService.updatePhysicalSchema(publishId, physicalSchema, currentOperator);
            }
            publishRecordService.updateStatus(
                    publishId,
                    DorisPublishStatusEnum.VERIFY_FAILED,
                    errorMessage(ex),
                    null,
                    new Date(),
                    null,
                    currentOperator);
        }
        return toPublishVO(dimensionDorisPublishDao.queryById(publishId));
    }

    @Override
    public List<DimensionDorisPublishVO> history(String tableId) {
        requirePhysicalTable(tableId);
        List<DimensionDorisPublishPO> records = dimensionDorisPublishDao.queryList(
                new QueryWrapper<DimensionDorisPublishPO>()
                        .eq("table_id", tableId)
                        .orderByDesc("create_time"));
        return safeList(records).stream().map(this::toPublishVO).collect(Collectors.toList());
    }

    private DdlRequest buildDdlRequest(
            DimensionTablePO table,
            List<DimensionTableFieldPO> fields,
            DimensionDorisPublishDTO dto,
            String database) {
        DorisDataModelEnum previousModel = null;
        List<String> previousKeys = Collections.emptyList();
        String previousPhysicalSchema = null;
        DimensionDorisPublishPO previous = latestSuccessfulPublish(
                table.getId(), dto.getDatasourceId(), database, table.getTableName());
        if (previous != null) {
            previousModel = inferPreviousTableModel(previous);
            previousKeys = readPreviousKeyFields(previous, previousModel);
            previousPhysicalSchema = previous.getPhysicalSchema();
        }
        DorisOptions options = new DorisOptions(
                DorisTableModel.valueOf(dto.getTableModel().name()),
                previousModel == null ? null : DorisTableModel.valueOf(previousModel.name()),
                previousKeys,
                dto.getReplicationNum(),
                previousPhysicalSchema);
        return new DdlRequest(
                toTableDefinition(table, fields, database),
                DdlPublishMode.INCREMENTAL,
                options);
    }

    private DdlTableDefinition toTableDefinition(
            DimensionTablePO table, List<DimensionTableFieldPO> fields, String database) {
        List<DdlColumnDefinition> columns = new ArrayList<>();
        for (DimensionTableFieldPO field : fields) {
            columns.add(new DdlColumnDefinition(
                    field.getFieldName(),
                    DdlDataType.valueOf(field.getDataType().getCode()),
                    field.getLength(),
                    field.getFieldPrecision(),
                    field.getFieldScale(),
                    field.getDatetimePrecision(),
                    field.getCanNull(),
                    Boolean.TRUE.equals(field.getPrimaryFlag()),
                    field.getDefaultValue(),
                    StringUtils.defaultIfBlank(field.getRemark(), field.getCnName())));
        }
        return new DdlTableDefinition(
                database,
                table.getTableName(),
                StringUtils.defaultIfBlank(table.getCnName(), table.getRemark()),
                columns);
    }

    private DimensionDorisPublishPO createPublishRecord(
            DimensionTablePO table,
            VersionManagementPO version,
            DataSource datasource,
            DimensionDorisPublishDTO dto,
            DdlPlan plan,
            DdlPublishMode publishMode,
            String database,
            String operator) {
        DimensionDorisPublishPO publish = new DimensionDorisPublishPO();
        publish.setTableId(table.getId());
        publish.setVersionId(version == null ? null : version.getId());
        publish.setVersionNumber(version == null ? null : version.getVersionNumber());
        publish.setDatasourceId(datasource.getId());
        publish.setDatasourceName(datasource.getName());
        publish.setTargetDatabase(database);
        publish.setTargetTable(table.getTableName());
        publish.setTableModel(dto.getTableModel());
        publish.setPublishMode(DorisPublishModeEnum.valueOf(publishMode.name()));
        publish.setPublishRemark(StringUtils.trimToNull(dto.getPublishRemark()));
        publish.setKeyFields(serializeKeyFields(plan.getKeyFields()));
        publish.setDdlContent(plan.getDdlContent());
        publish.setDdlHash(sha256(plan.getDdlContent()));
        publish.setStatus(DorisPublishStatusEnum.PENDING);
        publish.setProjectCode(null);
        publish.initInsert();
        publish.setCreateBy(operator);
        publish.setUpdateBy(operator);
        return publish;
    }

    private void markPublishFailed(
            DimensionDorisPublishPO publish,
            Date startedAt,
            long startedMillis,
            String operator,
            Exception exception) {
        Date finishedAt = new Date();
        long duration = System.currentTimeMillis() - startedMillis;
        String message = errorMessage(exception);
        try {
            publishRecordService.updateStatus(
                    publish.getId(), DorisPublishStatusEnum.FAILED, message,
                    startedAt, finishedAt, duration, operator);
        } catch (Exception updateException) {
            log.error("Failed to persist Doris publish failure state: publishId={}",
                    publish.getId(), updateException);
        }
        publish.setStatus(DorisPublishStatusEnum.FAILED);
        publish.setErrorMessage(StringUtils.left(message, 4000));
        publish.setFinishedAt(finishedAt);
        publish.setExecutionDurationMs(duration);
        log.error("Doris publish interrupted: publishId={}, tableId={}",
                publish.getId(), publish.getTableId(), exception);
    }

    private DimensionDorisPublishPO latestSuccessfulPublish(
            String tableId, Integer datasourceId, String database, String table) {
        return dimensionDorisPublishDao.queryLatestSuccessful(
                tableId, datasourceId, database, table);
    }

    private DorisDataModelEnum inferPreviousTableModel(DimensionDorisPublishPO previous) {
        if (previous.getTableModel() != null) {
            return previous.getTableModel();
        }
        return StringUtils.containsIgnoreCase(previous.getDdlContent(), "UNIQUE KEY")
                ? DorisDataModelEnum.UNIQUE
                : DorisDataModelEnum.DUPLICATE;
    }

    private List<String> readPreviousKeyFields(
            DimensionDorisPublishPO previous, DorisDataModelEnum previousModel) {
        if (StringUtils.isNotBlank(previous.getKeyFields())) {
            try {
                JsonNode fields = objectMapper.readTree(previous.getKeyFields());
                if (fields != null && fields.isArray()) {
                    List<String> names = new ArrayList<>();
                    fields.forEach(field -> {
                        if (field.isTextual()) {
                            names.add(field.asText());
                        }
                    });
                    return names;
                }
            } catch (JsonProcessingException ex) {
                throw new IllegalArgumentException("无法解析历史发布记录中的 Key 字段快照", ex);
            }
        }

        String ddlContent = StringUtils.defaultString(previous.getDdlContent());
        if (previousModel == DorisDataModelEnum.UNIQUE) {
            Matcher matcher = Pattern.compile("(?is)\\bUNIQUE\\s+KEY\\s*\\(([^)]*)\\)")
                    .matcher(ddlContent);
            if (!matcher.find()) {
                throw new IllegalArgumentException("无法识别历史 UNIQUE KEY 定义，请使用“删除重建”。");
            }
            List<String> names = new ArrayList<>();
            for (String part : matcher.group(1).split(",")) {
                String name = part.replace("`", "").trim();
                if (!name.isEmpty()) {
                    names.add(name);
                }
            }
            return names;
        }

        Matcher firstColumn = Pattern.compile("(?is)CREATE TABLE.*?\\(\\s*`([^`]+)`\\s+")
                .matcher(ddlContent);
        if (!firstColumn.find()) {
            throw new IllegalArgumentException("无法识别历史 DUPLICATE 表的首列定义，请使用“删除重建”。");
        }
        return Collections.singletonList(firstColumn.group(1));
    }

    private String serializeKeyFields(List<String> keyFields) {
        try {
            return objectMapper.writeValueAsString(keyFields);
        } catch (Exception ex) {
            throw new IllegalStateException("序列化 Doris Key 字段快照失败", ex);
        }
    }

    private VersionManagementPO latestVersion(String tableId) {
        List<VersionManagementPO> versions = versionManagementDao.queryList(
                new QueryWrapper<VersionManagementPO>()
                        .eq("source_table_id", tableId)
                        .eq("version_type", VERSION_TYPE)
                        .orderByDesc("version_number"));
        return safeList(versions).isEmpty() ? null : versions.get(0);
    }

    private DimensionTablePO requirePhysicalTable(String tableId) {
        if (StringUtils.isBlank(tableId)) {
            throw new IllegalArgumentException("维度表ID不能为空");
        }
        DimensionTablePO table = dimensionTableDao.queryById(tableId);
        if (table == null) {
            throw new IllegalArgumentException("维度建模记录不存在或不属于当前项目");
        }
        if (table.getTableType() == DimensionTableTypeEnum.DIM) {
            throw new IllegalArgumentException("DIM 是逻辑维度定义，不生成 Doris 物理表");
        }
        if (table.getTableType() == null) {
            throw new IllegalArgumentException("模型类型不能为空");
        }
        return table;
    }

    private void requireSubmitted(DimensionTablePO table) {
        if (!Boolean.TRUE.equals(table.getSubmit())) {
            throw new IllegalArgumentException("请先提交维度模型，再预览或发布 Doris 建表");
        }
    }

    private List<DimensionTableFieldPO> listFields(String tableId) {
        List<DimensionTableFieldPO> fields = dimensionTableFieldDao.queryList(
                new QueryWrapper<DimensionTableFieldPO>()
                        .eq("table_id", tableId)
                        .orderByAsc("ordinal")
                        .orderByAsc("create_time"));
        return safeList(fields);
    }

    private void validatePublishRequest(DimensionDorisPublishDTO dto) {
        if (dto == null) {
            throw new IllegalArgumentException("Doris 发布参数不能为空");
        }
        if (dto.getDatasourceId() == null) {
            throw new IllegalArgumentException("请选择 Doris 数据源");
        }
        if (dto.getTableModel() == null) {
            throw new IllegalArgumentException("请选择 Doris 表类型");
        }
        if (StringUtils.length(dto.getPublishRemark()) > 2048) {
            throw new IllegalArgumentException("发布备注不能超过 2048 个字符");
        }
        if (dto.getReplicationNum() != null
                && (dto.getReplicationNum() < 1 || dto.getReplicationNum() > 3)) {
            throw new IllegalArgumentException("Doris 副本数只能设置为 1、2 或 3");
        }
    }

    /** Opens a JDBC session and catalog through the configured datasource plugin. */
    private DdlSession openSession(DataSource datasource) throws Exception {
        return sessionFactory.open(new DdlConnectionInfo(
                datasource.getType().name(),
                datasource.getConnectionParams()));
    }

    private void validateDatasource(DataSource datasource) {
        if (datasource == null || datasource.getType() != DbType.DORIS) {
            throw new IllegalArgumentException("物理建表发布目前仅支持 Doris 数据源");
        }
    }

    private DimensionDorisFieldTypeOptionVO toFieldTypeOptionVO(DdlFieldTypeOption option) {
        return new DimensionDorisFieldTypeOptionVO(
                option.getCode(),
                option.getLabel(),
                option.getParameterType(),
                option.getMaxLength(),
                option.getMaxPrecision(),
                option.getMaxScale());
    }

    private DdlPublishMode effectivePublishMode(DdlPlan plan) {
        return plan.getPublishMode() == null ? DdlPublishMode.INCREMENTAL : plan.getPublishMode();
    }

    private DorisPublishModeEnum toPublishMode(DdlPlan plan) {
        return DorisPublishModeEnum.valueOf(effectivePublishMode(plan).name());
    }

    private DimensionDorisPublishVO toPublishVO(DimensionDorisPublishPO publish) {
        if (publish == null) {
            return null;
        }
        DimensionDorisPublishVO vo = new DimensionDorisPublishVO();
        BeanUtils.copyProperties(publish, vo);
        if (publish.getStatus() != DorisPublishStatusEnum.VERIFY_FAILED) {
            vo.setPhysicalSchema(null);
        }
        vo.setNoChanges(
                StringUtils.startsWith(publish.getDdlContent(), "-- 无需变更")
                        || StringUtils.startsWith(publish.getDdlContent(), "-- 当前 Doris 物理表结构与模型一致")
                        || StringUtils.startsWith(publish.getDdlContent(), "-- 当前目标表结构与模型一致"));
        return vo;
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte item : digest) {
                hex.append(String.format("%02x", item));
            }
            return hex.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("计算 DDL 指纹失败", ex);
        }
    }

    private String errorMessage(Throwable exception) {
        String fallback = exception == null
                ? "Doris 发布失败"
                : exception.getClass().getSimpleName();
        Pattern replicationPattern = Pattern.compile(
                "replication\\s+num\\s+is\\s+(\\d+).*?available\\s+backend\\s+num\\s+is\\s+(\\d+)",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        for (Throwable current = exception; current != null; current = current.getCause()) {
            String message = StringUtils.trimToNull(current.getMessage());
            if (message == null) {
                continue;
            }
            Matcher replicationError = replicationPattern.matcher(message);
            if (replicationError.find()) {
                return "Doris 集群副本配置不匹配：本次请求 "
                        + replicationError.group(1) + " 个副本，但当前可用 BE 只有 "
                        + replicationError.group(2)
                        + " 个。请调整副本策略或检查 Doris BE 状态。";
            }
            String normalized = message.toLowerCase(java.util.Locale.ROOT);
            if (normalized.contains("failed to find enough host with tag")
                    || (normalized.contains("replication") && normalized.contains("available backend"))) {
                return "Doris 集群指定 Tag 下的可用 BE 数量不足。请检查 BE 节点的 Alive、"
                        + "SystemDecommissioned 和 Tag 状态，并调整副本策略。";
            }
            if (fallback.equals(exception == null ? "" : exception.getClass().getSimpleName())) {
                fallback = message;
            }
        }
        return fallback;
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? Collections.<T>emptyList() : values;
    }
}
