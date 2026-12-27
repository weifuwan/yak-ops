package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public interface DataServiceApiDao extends IDao<DataServiceApiPO> {

    DataServiceApiPO queryByIdAndProject(long id, long projectCode);

    DataServiceApiPO queryByPath(String path);

    DataServiceApiPO queryPublishedByPath(String path);

    List<DataServiceApiPO> queryByProject(long projectCode, String keyword, Boolean enabled, String authMode);

    IPage<DataServiceApiPO> queryPageByProject(Page<DataServiceApiPO> page, long projectCode,
                                               String keyword, Boolean enabled, String authMode,
                                               String directory, String viewer, boolean includePrivate);

    List<String> queryDirectories(long projectCode, String viewer, boolean includePrivate);

    List<DataServiceApiPO> queryAllByProject(long projectCode);

    long countByProject(long projectCode);

    boolean existsByPath(String path, Long excludeId);
}
