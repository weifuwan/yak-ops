package io.yak.ops.dao.repository.impl.modeling;

import io.yak.ops.dao.entity.ModelEditorPO;
import io.yak.ops.dao.mapper.ModelEditorMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.modeling.ModelEditorDao;
import lombok.NonNull;
import org.springframework.stereotype.Repository;

@Repository
public class ModelEditorDaoImpl extends BaseDao<ModelEditorPO, ModelEditorMapper> implements ModelEditorDao {

    public ModelEditorDaoImpl(@NonNull ModelEditorMapper mapper) {
        super(mapper);
    }
}
