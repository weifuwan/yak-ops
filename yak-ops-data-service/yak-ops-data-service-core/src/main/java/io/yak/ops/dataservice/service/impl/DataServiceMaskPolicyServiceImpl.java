package io.yak.ops.dataservice.service.impl;

import io.yak.ops.common.service.BaseServiceImpl;
import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.entity.DataServiceApiVersionPO;
import io.yak.ops.dao.entity.DataServiceMaskPolicyPO;
import io.yak.ops.dao.repository.dataservice.DataServiceApiDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiVersionDao;
import io.yak.ops.dao.repository.dataservice.DataServiceMaskPolicyDao;
import io.yak.ops.dataservice.api.dto.DataServiceFilterConfig;
import io.yak.ops.dataservice.api.dto.DataServiceMaskPolicyRequest;
import io.yak.ops.dataservice.api.vo.DataServiceMaskPolicyVO;
import io.yak.ops.dataservice.domain.exception.DataServiceNotFoundException;
import io.yak.ops.dataservice.execution.DataServiceFilterProcessor;
import io.yak.ops.dataservice.service.DataServiceMaskPolicyService;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataServiceMaskPolicyServiceImpl extends BaseServiceImpl
        implements DataServiceMaskPolicyService {

    private static final String[][] BUILTIN_POLICIES = {
            {"手机号", DataServiceFilterProcessor.MASK_PHONE, "保留前 3 位与后 4 位"},
            {"邮箱", DataServiceFilterProcessor.MASK_EMAIL, "保留首字符与域名"},
            {"身份证号", DataServiceFilterProcessor.MASK_ID_CARD, "保留前 6 位与后 4 位"},
            {"姓名", DataServiceFilterProcessor.MASK_NAME, "保留姓氏，其余字符打码"},
            {"银行卡号", DataServiceFilterProcessor.MASK_BANK_CARD, "保留后 4 位"},
    };

    private final DataServiceMaskPolicyDao maskPolicyDao;
    private final DataServiceApiDao apiDao;
    private final DataServiceApiVersionDao versionDao;
    private final DataServiceFilterProcessor filterProcessor;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<DataServiceMaskPolicyVO> listPolicies(long projectCode) {
        ensureDefaults(projectCode);
        List<DataServiceMaskPolicyPO> rows = maskPolicyDao.queryByProject(projectCode);
        List<DataServiceMaskPolicyVO> result = new ArrayList<>(rows.size());
        for (DataServiceMaskPolicyPO row : rows) {
            result.add(toView(row));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceMaskPolicyVO createPolicy(long projectCode, DataServiceMaskPolicyRequest request) {
        ValidatedPolicy values = validate(projectCode, request, null);
        Date now = new Date();
        DataServiceMaskPolicyPO po = new DataServiceMaskPolicyPO();
        po.setProjectCode(projectCode);
        po.setName(values.name);
        po.setMaskType(values.maskType);
        po.setPattern(values.pattern);
        po.setReplacement(values.replacement);
        po.setDescription(values.description);
        po.setBuiltin(false);
        po.setEnabled(values.enabled);
        po.setCreateTime(now);
        po.setUpdateTime(now);
        maskPolicyDao.insert(po);
        return toView(po);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataServiceMaskPolicyVO updatePolicy(long projectCode, long policyId,
                                                DataServiceMaskPolicyRequest request) {
        DataServiceMaskPolicyPO existing = requirePolicy(projectCode, policyId);
        if (Boolean.TRUE.equals(existing.getBuiltin())) {
            throw new IllegalArgumentException("内置脱敏策略不支持修改");
        }
        ValidatedPolicy values = validate(projectCode, request, policyId);
        boolean enabled = request.getEnabled() == null
                ? Boolean.TRUE.equals(existing.getEnabled()) : values.enabled;
        if (Boolean.TRUE.equals(existing.getEnabled()) && !enabled) {
            ensureNotReferenced(projectCode, policyId, "禁用");
        }
        existing.setName(values.name);
        existing.setMaskType(values.maskType);
        existing.setPattern(values.pattern);
        existing.setReplacement(values.replacement);
        existing.setDescription(values.description);
        existing.setEnabled(enabled);
        existing.setUpdateTime(new Date());
        maskPolicyDao.updateById(existing);
        return toView(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePolicy(long projectCode, long policyId) {
        DataServiceMaskPolicyPO existing = requirePolicy(projectCode, policyId);
        if (Boolean.TRUE.equals(existing.getBuiltin())) {
            throw new IllegalArgumentException("内置脱敏策略不支持删除");
        }
        ensureNotReferenced(projectCode, policyId, "删除");
        maskPolicyDao.deleteById(policyId);
    }

    @Override
    public void validateReferences(long projectCode, DataServiceFilterConfig config) {
        if (config == null || config.getResponse() == null || config.getResponse().getMasks() == null) {
            return;
        }
        for (DataServiceFilterConfig.MaskRule mask : config.getResponse().getMasks()) {
            if (mask == null || mask.getPolicyId() == null) {
                continue;
            }
            DataServiceMaskPolicyPO policy = maskPolicyDao.queryByIdAndProject(
                    mask.getPolicyId(), projectCode);
            if (policy == null) {
                throw new IllegalArgumentException("脱敏策略不存在：" + mask.getPolicyId());
            }
            if (!Boolean.TRUE.equals(policy.getEnabled())) {
                throw new IllegalArgumentException("脱敏策略已禁用：" + policy.getName());
            }
        }
    }

    private void ensureDefaults(long projectCode) {
        List<DataServiceMaskPolicyPO> existing = maskPolicyDao.queryByProject(projectCode);
        for (DataServiceMaskPolicyPO policy : existing) {
            if (Boolean.TRUE.equals(policy.getBuiltin())) {
                return;
            }
        }
        Set<String> names = new HashSet<>();
        for (DataServiceMaskPolicyPO policy : existing) {
            names.add(policy.getName());
        }
        Date now = new Date();
        for (String[] definition : BUILTIN_POLICIES) {
            if (names.contains(definition[0])) {
                continue;
            }
            DataServiceMaskPolicyPO policy = new DataServiceMaskPolicyPO();
            policy.setProjectCode(projectCode);
            policy.setName(definition[0]);
            policy.setMaskType(definition[1]);
            policy.setDescription(definition[2]);
            policy.setBuiltin(true);
            policy.setEnabled(true);
            policy.setCreateTime(now);
            policy.setUpdateTime(now);
            maskPolicyDao.insert(policy);
        }
    }

    private ValidatedPolicy validate(long projectCode, DataServiceMaskPolicyRequest request, Long excludeId) {
        if (request == null) {
            throw new IllegalArgumentException("脱敏策略配置不能为空");
        }
        String name = StringUtils.trimToNull(request.getName());
        if (name == null) {
            throw new IllegalArgumentException("策略名称不能为空");
        }
        if (name.length() > 128) {
            throw new IllegalArgumentException("策略名称不能超过 128 个字符");
        }
        if (maskPolicyDao.existsByProjectAndName(projectCode, name, excludeId)) {
            throw new IllegalArgumentException("脱敏策略名称已存在：" + name);
        }
        String maskType = StringUtils.trimToEmpty(request.getMaskType()).toUpperCase(Locale.ROOT);
        if (!DataServiceFilterProcessor.MASK_TYPES.contains(maskType)) {
            throw new IllegalArgumentException("不支持的脱敏类型：" + request.getMaskType());
        }
        String pattern = StringUtils.trimToNull(request.getPattern());
        String replacement = StringUtils.trimToNull(request.getReplacement());
        if (DataServiceFilterProcessor.MASK_CUSTOM.equals(maskType)) {
            if (pattern != null) {
                if (pattern.length() > 300) {
                    throw new IllegalArgumentException("脱敏正则表达式不能超过 300 个字符");
                }
                try {
                    Pattern.compile(pattern);
                } catch (PatternSyntaxException exception) {
                    throw new IllegalArgumentException(
                            "脱敏正则表达式无效：" + exception.getDescription(), exception);
                }
            }
            if (replacement != null && replacement.length() > 100) {
                throw new IllegalArgumentException("脱敏替换内容不能超过 100 个字符");
            }
            if (replacement == null) {
                replacement = "****";
            }
        } else {
            pattern = null;
            replacement = null;
        }
        String description = StringUtils.trimToNull(request.getDescription());
        if (description != null && description.length() > 500) {
            throw new IllegalArgumentException("策略说明不能超过 500 个字符");
        }
        boolean enabled = request.getEnabled() == null || Boolean.TRUE.equals(request.getEnabled());
        return new ValidatedPolicy(name, maskType, pattern, replacement, description, enabled);
    }

    private DataServiceMaskPolicyPO requirePolicy(long projectCode, long policyId) {
        DataServiceMaskPolicyPO policy = maskPolicyDao.queryByIdAndProject(policyId, projectCode);
        if (policy == null) {
            throw new DataServiceNotFoundException("脱敏策略不存在：" + policyId);
        }
        return policy;
    }

    private void ensureNotReferenced(long projectCode, long policyId, String action) {
        List<DataServiceApiPO> apis = apiDao.queryAllByProject(projectCode);
        for (DataServiceApiPO api : apis) {
            if (references(api.getFilterConfigJson(), policyId)) {
                throw new IllegalArgumentException(
                        "脱敏策略正在被 API「" + api.getName() + "」使用，无法" + action);
            }
        }
        List<DataServiceApiVersionPO> versions = versionDao.queryByProject(projectCode);
        for (DataServiceApiVersionPO version : versions) {
            if (references(version.getFilterConfigJson(), policyId)) {
                throw new IllegalArgumentException("脱敏策略正在被 API「" + version.getName()
                        + "」的版本 V" + version.getVersionNo() + " 使用，无法" + action);
            }
        }
    }

    private boolean references(String filterConfigJson, long policyId) {
        DataServiceFilterConfig config = filterProcessor.parseOrEmpty(filterConfigJson);
        if (config.getResponse() == null || config.getResponse().getMasks() == null) {
            return false;
        }
        for (DataServiceFilterConfig.MaskRule mask : config.getResponse().getMasks()) {
            if (mask != null && mask.getPolicyId() != null && mask.getPolicyId() == policyId) {
                return true;
            }
        }
        return false;
    }

    private DataServiceMaskPolicyVO toView(DataServiceMaskPolicyPO po) {
        DataServiceMaskPolicyVO vo = new DataServiceMaskPolicyVO();
        vo.setId(po.getId());
        vo.setProjectCode(po.getProjectCode());
        vo.setName(po.getName());
        vo.setMaskType(po.getMaskType());
        vo.setPattern(po.getPattern());
        vo.setReplacement(po.getReplacement());
        vo.setDescription(po.getDescription());
        vo.setBuiltin(Boolean.TRUE.equals(po.getBuiltin()));
        vo.setEnabled(Boolean.TRUE.equals(po.getEnabled()));
        vo.setCreateTime(po.getCreateTime());
        vo.setUpdateTime(po.getUpdateTime());
        return vo;
    }

    private static final class ValidatedPolicy {

        private final String name;
        private final String maskType;
        private final String pattern;
        private final String replacement;
        private final String description;
        private final boolean enabled;

        private ValidatedPolicy(String name, String maskType, String pattern, String replacement,
                                String description, boolean enabled) {
            this.name = name;
            this.maskType = maskType;
            this.pattern = pattern;
            this.replacement = replacement;
            this.description = description;
            this.enabled = enabled;
        }
    }
}
