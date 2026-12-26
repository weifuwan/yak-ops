package io.yak.ops.api.service;

import io.yak.ops.api.dto.dataquality.DataQualityTagAssignmentRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTagRequest;
import io.yak.ops.api.vo.DataQualityTagVO;
import io.yak.ops.dao.entity.User;

import java.util.List;

public interface DataQualityTagService {

    List<DataQualityTagVO> listTags(User user, long projectCode);

    DataQualityTagVO createTag(User user, long projectCode, DataQualityTagRequest request);

    void deleteTag(User user, long projectCode, long id);

    void updateRuleTags(User user, long projectCode, DataQualityTagAssignmentRequest request);

    void updateMonitorTags(User user, long projectCode, DataQualityTagAssignmentRequest request);
}
