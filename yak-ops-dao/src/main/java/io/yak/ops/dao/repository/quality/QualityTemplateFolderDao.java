package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityTemplateFolderPO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface QualityTemplateFolderDao extends IDao<QualityTemplateFolderPO> {

    QualityTemplateFolderPO queryByIdAndProjectCode(long id, long projectCode);

    QualityTemplateFolderPO queryByName(long projectCode, long parentId, String folderName, Long excludeId);

    List<QualityTemplateFolderPO> queryByProject(long projectCode);

    long countByParentId(long projectCode, long parentId);
}
