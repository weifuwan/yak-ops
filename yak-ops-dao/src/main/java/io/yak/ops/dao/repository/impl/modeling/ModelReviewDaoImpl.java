package io.yak.ops.dao.repository.impl.modeling;

import io.yak.ops.dao.entity.ModelReviewPO;
import io.yak.ops.dao.mapper.ModelReviewMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.modeling.ModelReviewDao;
import lombok.NonNull;
import org.springframework.stereotype.Repository;

@Repository
public class ModelReviewDaoImpl extends BaseDao<ModelReviewPO, ModelReviewMapper> implements ModelReviewDao {

    public ModelReviewDaoImpl(@NonNull ModelReviewMapper mapper) {
        super(mapper);
    }
}
