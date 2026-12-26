package io.yak.ops.api.service;

import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.modeling.api.vo.ReviewableAsset;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.yak.ops.dao.entity.ModelReviewPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.modeling.api.dto.dimension.DimensionDorisPublishDTO;

import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

public interface ModelReviewService {

    Map<String, Boolean> access(User user, long projectCode);

    <T> T create(User user, ModelAsset type, Object dto, Supplier<T> save, Function<T, String> id);

    <T> T edit(User user, ModelAsset type, String id, Object dto, Supplier<T> save);

    <T> T submit(User user, ModelAsset type, String id, Supplier<T> approve, Supplier<T> pending);

    <T> T delete(User user, ModelAsset type, Iterable<String> ids, Supplier<T> delete);

    Map<String, Object> details(User user, ModelAsset type, String id);

    Map<String, Object> compare(ModelAsset type, String id, Integer version);

    <T extends ReviewableAsset> PageInfo<T> page(ModelAsset type, IPage<T> page);

    PageInfo<ModelReviewPO> pending(int pageNo, int pageSize);

    void collaborate(User user, ModelAsset type, String id, int userId, String action);

    void decide(User user, ModelAsset type, String id, String revision, boolean approve, String reason,
                DimensionDorisPublishDTO target);

    void verifyPublish(User user, String id, DimensionDorisPublishDTO target);
}
