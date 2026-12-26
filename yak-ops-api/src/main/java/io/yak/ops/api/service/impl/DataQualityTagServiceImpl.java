package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.dataquality.DataQualityTagAssignmentRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTagRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityTagService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityTagVO;
import io.yak.ops.dao.entity.QualityMonitorTagPO;
import io.yak.ops.dao.entity.QualityRuleTagPO;
import io.yak.ops.dao.entity.QualityTagPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.quality.QualityMonitorDao;
import io.yak.ops.dao.repository.quality.QualityMonitorTagDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.dao.repository.quality.QualityRuleTagDao;
import io.yak.ops.dao.repository.quality.QualityTagDao;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityTagServiceImpl implements DataQualityTagService {

    private static final int MAX_ASSIGNMENT_TARGETS = 200;
    private static final int MAX_TAG_NAME_LENGTH = 50;
    private static final int MAX_COLOR_LENGTH = 32;

    private final ProjectService projectService;
    private final QualityTagDao qualityTagDao;
    private final QualityRuleTagDao qualityRuleTagDao;
    private final QualityMonitorTagDao qualityMonitorTagDao;
    private final QualityRuleDao qualityRuleDao;
    private final QualityMonitorDao qualityMonitorDao;
    private final DataQualityRuleSupport ruleSupport;

    @Override
    public List<DataQualityTagVO> listTags(User user, long projectCode) {
        authorizeRead(user, projectCode);
        List<DataQualityTagVO> result = new ArrayList<>();
        for (QualityTagPO tag : qualityTagDao.queryByProjectCode(projectCode)) {
            result.add(ruleSupport.toTagVO(tag));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityTagVO createTag(User user, long projectCode, DataQualityTagRequest request) {
        authorizeWrite(user, projectCode);
        if (request == null) {
            throw badRequest("标签参数不能为空");
        }
        String tagName = StringUtils.trimToNull(request.getTagName());
        if (tagName == null || tagName.length() > MAX_TAG_NAME_LENGTH) {
            throw badRequest("标签名称不能为空且不能超过 " + MAX_TAG_NAME_LENGTH + " 个字符");
        }
        String color = StringUtils.trimToNull(request.getColor());
        if (color != null && color.length() > MAX_COLOR_LENGTH) {
            throw badRequest("标签颜色不能超过 " + MAX_COLOR_LENGTH + " 个字符");
        }
        if (qualityTagDao.queryByName(projectCode, tagName) != null) {
            throw badRequest("当前项目已存在同名标签");
        }
        Date now = new Date();
        QualityTagPO tag = new QualityTagPO();
        tag.setProjectCode(projectCode);
        tag.setTagName(tagName);
        tag.setColor(color);
        tag.setCreatedBy(actor(user));
        tag.setCreateTime(now);
        tag.setUpdateTime(now);
        qualityTagDao.insert(tag);
        return ruleSupport.toTagVO(tag);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTag(User user, long projectCode, long id) {
        authorizeWrite(user, projectCode);
        QualityTagPO tag = qualityTagDao.queryByIdAndProjectCode(id, projectCode);
        if (tag == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        qualityRuleTagDao.deleteByTagId(projectCode, id);
        qualityMonitorTagDao.deleteByTagId(projectCode, id);
        if (!qualityTagDao.deleteByIdAndProjectCode(id, projectCode)) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateRuleTags(User user, long projectCode, DataQualityTagAssignmentRequest request) {
        authorizeWrite(user, projectCode);
        Assignment assignment = validateAssignment(projectCode, request);
        if (qualityRuleDao.queryByIdsAndProjectCode(assignment.targetIds, projectCode).size() != assignment.targetIds
                .size()) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        if (!assignment.removeTagIds.isEmpty()) {
            qualityRuleTagDao.deleteByRuleIdsAndTagIds(projectCode, assignment.targetIds,
                    assignment.removeTagIds);
        }
        Set<String> existing = new HashSet<>();
        for (QualityRuleTagPO relation : qualityRuleTagDao.queryByRuleIds(projectCode, assignment.targetIds)) {
            existing.add(relation.getRuleId() + ":" + relation.getTagId());
        }
        Date now = new Date();
        List<QualityRuleTagPO> additions = new ArrayList<>();
        for (Long ruleId : assignment.targetIds) {
            for (Long tagId : assignment.addTagIds) {
                if (existing.add(ruleId + ":" + tagId)) {
                    QualityRuleTagPO relation = new QualityRuleTagPO();
                    relation.setProjectCode(projectCode);
                    relation.setRuleId(ruleId);
                    relation.setTagId(tagId);
                    relation.setCreateTime(now);
                    additions.add(relation);
                }
            }
        }
        qualityRuleTagDao.insertBatch(additions);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateMonitorTags(User user, long projectCode, DataQualityTagAssignmentRequest request) {
        authorizeWrite(user, projectCode);
        Assignment assignment = validateAssignment(projectCode, request);
        if (qualityMonitorDao.queryByIdsAndProjectCode(assignment.targetIds, projectCode).size() != assignment.targetIds
                .size()) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        if (!assignment.removeTagIds.isEmpty()) {
            qualityMonitorTagDao.deleteByMonitorIdsAndTagIds(projectCode, assignment.targetIds,
                    assignment.removeTagIds);
        }
        Set<String> existing = new HashSet<>();
        for (QualityMonitorTagPO relation : qualityMonitorTagDao.queryByMonitorIds(projectCode,
                assignment.targetIds)) {
            existing.add(relation.getMonitorId() + ":" + relation.getTagId());
        }
        Date now = new Date();
        List<QualityMonitorTagPO> additions = new ArrayList<>();
        for (Long monitorId : assignment.targetIds) {
            for (Long tagId : assignment.addTagIds) {
                if (existing.add(monitorId + ":" + tagId)) {
                    QualityMonitorTagPO relation = new QualityMonitorTagPO();
                    relation.setProjectCode(projectCode);
                    relation.setMonitorId(monitorId);
                    relation.setTagId(tagId);
                    relation.setCreateTime(now);
                    additions.add(relation);
                }
            }
        }
        qualityMonitorTagDao.insertBatch(additions);
    }

    private Assignment validateAssignment(long projectCode, DataQualityTagAssignmentRequest request) {
        if (request == null) {
            throw badRequest("标签变更参数不能为空");
        }
        List<Long> targetIds = normalizeIds(request.getIds(), "请选择需要编辑标签的对象", true);
        List<Long> addTagIds = normalizeIds(request.getAddTagIds(), null, false);
        List<Long> removeTagIds = normalizeIds(request.getRemoveTagIds(), null, false);
        if (addTagIds.isEmpty() && removeTagIds.isEmpty()) {
            throw badRequest("请选择需要添加或移除的标签");
        }
        for (Long tagId : addTagIds) {
            if (removeTagIds.contains(tagId)) {
                throw badRequest("同一标签不能同时添加和移除：" + tagId);
            }
        }
        Set<Long> allTagIds = new LinkedHashSet<>(addTagIds);
        allTagIds.addAll(removeTagIds);
        if (qualityTagDao.queryByIdsAndProjectCode(allTagIds, projectCode).size() != allTagIds.size()) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        Assignment assignment = new Assignment();
        assignment.targetIds = targetIds;
        assignment.addTagIds = addTagIds;
        assignment.removeTagIds = removeTagIds;
        return assignment;
    }

    private static List<Long> normalizeIds(List<Long> ids, String emptyMessage, boolean enforceTargetLimit) {
        List<Long> result = new ArrayList<>();
        if (ids == null || ids.isEmpty()) {
            if (emptyMessage != null) {
                throw badRequest(emptyMessage);
            }
            return result;
        }
        if (enforceTargetLimit && ids.size() > MAX_ASSIGNMENT_TARGETS) {
            throw badRequest("单次最多操作 " + MAX_ASSIGNMENT_TARGETS + " 个对象");
        }
        Set<Long> seen = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id == null || id <= 0) {
                throw badRequest("对象编号无效");
            }
            if (!seen.add(id)) {
                throw badRequest("对象不能重复选择：" + id);
            }
            result.add(id);
        }
        return result;
    }

    private void authorizeRead(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
    }

    private void authorizeWrite(User user, long projectCode) {
        projectService.checkHasProjectWritePermissionThrowException(user, projectCode);
    }

    private static String actor(User user) {
        if (user == null) {
            return "system";
        }
        return StringUtils.defaultIfBlank(user.getUserName(), String.valueOf(user.getId()));
    }

    private static ServiceException badRequest(String message) {
        return new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, message);
    }

    private static final class Assignment {

        private List<Long> targetIds;
        private List<Long> addTagIds;
        private List<Long> removeTagIds;
    }
}
