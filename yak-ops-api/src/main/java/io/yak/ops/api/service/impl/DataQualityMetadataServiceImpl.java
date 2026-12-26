package io.yak.ops.api.service.impl;

import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityMetadataService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityTableFieldVO;
import io.yak.ops.api.vo.DataQualityTableVO;
import io.yak.ops.api.vo.DataSourceSimpleInfoVO;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityMetadataServiceImpl implements DataQualityMetadataService {

    private final ProjectService projectService;
    private final QualityMetadataDao qualityMetadataDao;

    @Override
    public List<DataSourceSimpleInfoVO> listPublishedDataSources(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        return qualityMetadataDao.queryPublishedDataSources(projectCode).stream()
                .map(DataSourceSimpleInfoVO::new)
                .collect(Collectors.toList());
    }

    @Override
    public PageInfo<DataQualityTableVO> listPublishedTables(User user, long projectCode, int pageNo, int pageSize,
                                                            String keyword, Integer datasourceId, String owner,
                                                            Boolean unconfiguredOnly, Boolean unenabledRuleOnly,
                                                            Boolean monitorMissingOnly) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        String keywordLike = StringUtils.isBlank(keyword) ? null
                : "%" + keyword.trim().toLowerCase() + "%";
        IPage<PublishedQualityTableRow> page = qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(pageNo, pageSize), projectCode, keywordLike, datasourceId,
                StringUtils.trimToNull(owner), unconfiguredOnly, unenabledRuleOnly, monitorMissingOnly);
        List<DataQualityTableVO> rows = new ArrayList<>(page.getRecords().size());
        for (PublishedQualityTableRow row : page.getRecords()) {
            rows.add(toTableVO(row));
        }
        PageInfo<DataQualityTableVO> result = PageInfo.of(pageNo, pageSize);
        result.setTotalList(rows);
        result.setTotal((int) page.getTotal());
        return result;
    }

    @Override
    public DataQualityTableVO getPublishedTable(User user, long projectCode, String dimensionTableId) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        PublishedQualityTableRow row = qualityMetadataDao.queryPublishedTable(projectCode, dimensionTableId);
        if (row == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        DataQualityTableVO result = toTableVO(row);
        List<DataQualityTableFieldVO> fields = new ArrayList<>();
        for (DimensionTableFieldPO field : qualityMetadataDao.queryFields(projectCode, dimensionTableId)) {
            fields.add(toFieldVO(field));
        }
        result.setFields(fields);
        return result;
    }

    static DataQualityTableVO toTableVO(PublishedQualityTableRow row) {
        if (row == null) {
            return null;
        }
        DataQualityTableVO vo = new DataQualityTableVO();
        vo.setDimensionTableId(row.getDimensionTableId());
        vo.setDimensionTableName(row.getDimensionTableName());
        vo.setTableCnName(row.getTableCnName());
        vo.setRemark(row.getTableRemark());
        vo.setTableOwner(row.getTableOwner());
        vo.setPublishId(row.getPublishId());
        vo.setPublishVersionNumber(row.getPublishVersionNumber());
        vo.setDatasourceId(row.getDatasourceId());
        vo.setDatasourceName(row.getDatasourceName());
        vo.setDatabaseName(row.getDatabaseName());
        vo.setTargetTable(row.getTargetTable());
        vo.setPublishTime(row.getPublishTime());
        vo.setTableCreateTime(row.getTableCreateTime());
        vo.setFieldCount(row.getFieldCount());
        vo.setRuleCount(row.getRuleCount());
        vo.setEnabledRuleCount(row.getEnabledRuleCount());
        vo.setLinkedRuleCount(row.getLinkedRuleCount());
        vo.setMonitorCount(row.getMonitorCount());
        return vo;
    }

    static DataQualityTableFieldVO toFieldVO(DimensionTableFieldPO field) {
        DataQualityTableFieldVO vo = new DataQualityTableFieldVO();
        vo.setFieldId(field.getId());
        vo.setFieldName(field.getFieldName());
        vo.setCnName(field.getCnName());
        vo.setDataType(field.getDataType() == null ? null : field.getDataType().name());
        vo.setLength(field.getLength());
        vo.setPrecision(field.getFieldPrecision());
        vo.setScale(field.getFieldScale());
        vo.setCanNull(field.getCanNull());
        vo.setPrimaryFlag(field.getPrimaryFlag());
        vo.setRemark(field.getRemark());
        vo.setOrdinal(field.getOrdinal());
        return vo;
    }
}
