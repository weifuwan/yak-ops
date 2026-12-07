package io.yak.ops.modeling.ddl.doris;

import io.yak.ops.modeling.ddl.core.AbstractDdlDialect;
import io.yak.ops.modeling.ddl.doris.execution.StatementExecutor;
import io.yak.ops.modeling.ddl.doris.model.DorisOptions;
import io.yak.ops.modeling.ddl.doris.model.DorisTableModel;
import io.yak.ops.modeling.ddl.doris.planning.SchemaPlanner;
import io.yak.ops.modeling.ddl.doris.schema.DdlGenerator;
import io.yak.ops.modeling.ddl.doris.schema.SchemaInspector;
import io.yak.ops.modeling.ddl.doris.validation.ModelValidator;
import io.yak.ops.modeling.ddl.model.DdlFieldTypeOption;
import io.yak.ops.modeling.ddl.model.DdlPlan;
import io.yak.ops.modeling.ddl.model.DdlPublishMode;
import io.yak.ops.modeling.ddl.model.DdlRequest;
import io.yak.ops.modeling.ddl.session.DdlSession;
import java.util.List;
import org.springframework.stereotype.Component;

/** Doris implementation of the common DDL dialect contract. */
@Component
public class DorisDialect extends AbstractDdlDialect {

    private final ModelValidator validator;
    private final SchemaPlanner planner;
    private final StatementExecutor executor;
    private final SchemaInspector inspector;
    private final DdlGenerator generator;

    public DorisDialect(
            ModelValidator validator,
            SchemaPlanner planner,
            StatementExecutor executor,
            SchemaInspector inspector,
            DdlGenerator generator) {
        this.validator = validator;
        this.planner = planner;
        this.executor = executor;
        this.inspector = inspector;
        this.generator = generator;
    }

    @Override
    public String getDatabaseType() {
        return "DORIS";
    }

    @Override
    public List<DdlFieldTypeOption> getFieldTypeOptions() {
        return generator.getFieldTypeOptions();
    }

    @Override
    public void validate(DdlRequest request) {
        requireOptions(request, DorisOptions.class);
        validator.validate(request);
    }

    @Override
    public DdlPlan plan(DdlSession session, DdlRequest request) {
        return planner.plan(session.getConnection(), session.getCatalog(), request);
    }

    @Override
    public String execute(DdlSession session, DdlRequest request, DdlPlan plan, String publishId)
            throws Exception {
        String database = request.getTable().getDatabase();
        String tableName = request.getTable().getTableName();
        executor.execute(session.getConnection(), plan, database, tableName, publishId);

        DdlPublishMode publishMode = plan.getPublishMode() == null
                ? request.getPublishMode()
                : plan.getPublishMode();
        boolean recreate = publishMode == DdlPublishMode.DROP_RECREATE;
        DorisTableModel expectedModel = request.getOptions(DorisOptions.class).getTableModel();
        SchemaInspector.VerificationResult result = inspector.verify(
                session.getConnection(),
                session.getCatalog(),
                request.getTable(),
                expectedModel,
                plan.getKeyFields(),
                generator,
                !recreate);
        if (result.isMatched()) {
            return result.getPhysicalSchema();
        }

        throw new SchemaVerificationException(
                "Doris DDL 已执行，但物理结构校验未通过：" + result.getSummary(),
                result.getPhysicalSchema());
    }
}