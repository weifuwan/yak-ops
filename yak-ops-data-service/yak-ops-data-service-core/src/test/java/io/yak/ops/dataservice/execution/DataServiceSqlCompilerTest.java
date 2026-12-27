package io.yak.ops.dataservice.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DataServiceSqlCompilerTest {

    private final DataServiceSqlCompiler compiler = new DataServiceSqlCompiler();

    @Test
    void validatesSingleSelectOnly() {
        compiler.validateSelectOnly("select * from t where id = :id");
        assertThrows(IllegalArgumentException.class, () -> compiler.validateSelectOnly("update t set a = 1"));
        assertThrows(IllegalArgumentException.class, () -> compiler.validateSelectOnly("select 1; select 2"));
    }

    @Test
    void extractsNamedParametersOutsideLiteralsCommentsAndCasts() {
        String sql = "select ':ignored' as a, value::text as b, id -- :comment\n"
                + "from t /* :block */ where id = :id and name = :name";
        List<String> names = compiler.parameterNames(sql);
        assertEquals(Arrays.asList("id", "name"), names);
    }

    @Test
    void compilesNamedParametersToJdbcBindings() {
        Map<String, Object> params = new HashMap<>();
        params.put("id", 7);
        params.put("name", "alice");
        DataServiceSqlCompiler.CompiledSql compiled =
                compiler.compile("select * from t where id = :id and name = :name", params);
        assertTrue(compiled.getSql().contains("?"));
        assertEquals(Arrays.asList(7, "alice"), compiled.getParameters());
    }

    @Test
    void expandsCollectionParametersForInClauses() {
        Map<String, Object> params = new HashMap<>();
        params.put("ids", Arrays.asList(1L, 3L, 5L));
        params.put("name", "alice");
        DataServiceSqlCompiler.CompiledSql compiled = compiler.compile(
                "select * from t where name = :name and id in (:ids)", params);
        assertEquals("select * from t where name = ? and id in (?, ?, ?)", compiled.getSql());
        assertEquals(Arrays.asList("alice", 1L, 3L, 5L), compiled.getParameters());
        assertThrows(IllegalArgumentException.class, () -> compiler.compile(
                "select * from t where id in (:ids)",
                Collections.<String, Object>singletonMap("ids", Collections.emptyList())));
    }

    @Test
    void rejectsMissingNamedParameter() {
        assertThrows(IllegalArgumentException.class,
                () -> compiler.compile("select * from t where id = :id", new HashMap<String, Object>()));
    }

    @Test
    void translatesSqlSyntaxErrorsToFriendlyChineseMessages() {
        IllegalArgumentException misspelledKeyword = assertThrows(IllegalArgumentException.class,
                () -> compiler.validateSelectOnly("SELEC order_id FORM orders"));
        assertTrue(misspelledKeyword.getMessage().contains("无法识别的关键字「SELEC」"));
        assertTrue(misspelledKeyword.getMessage().contains("SELECT"));
        assertTrue(misspelledKeyword.getMessage().contains("第 1 行第 1 列"));
        assertTrue(misspelledKeyword.getCause() != null);

        IllegalArgumentException incomplete = assertThrows(IllegalArgumentException.class,
                () -> compiler.validateSelectOnly("SELECT id FROM orders WHERE"));
        assertTrue(incomplete.getMessage().contains("第 1 行第 23 列"));
        assertTrue(incomplete.getMessage().contains("SQL 语法错误"));
    }
}
