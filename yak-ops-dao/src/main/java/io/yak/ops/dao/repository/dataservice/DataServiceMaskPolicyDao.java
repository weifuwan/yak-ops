package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceMaskPolicyPO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface DataServiceMaskPolicyDao extends IDao<DataServiceMaskPolicyPO> {

    List<DataServiceMaskPolicyPO> queryByProject(long projectCode);

    DataServiceMaskPolicyPO queryByIdAndProject(long id, long projectCode);

    boolean existsByProjectAndName(long projectCode, String name, Long excludeId);
}
