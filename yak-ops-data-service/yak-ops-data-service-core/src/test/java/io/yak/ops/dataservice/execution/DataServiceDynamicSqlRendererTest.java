package io.yak.ops.dataservice.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DataServiceDynamicSqlRendererTest {

    private final DataServiceSqlCompiler compiler = new DataServiceSqlCompiler();

    @Test
    void rendersWhereAndIfConditions() {
        String template = "select id, name from orders "
                + "<where>"
                + "<if test=\"name != null and name != ''\">and name like CONCAT('%', :name, '%')</if>"
                + "<if test=\"minAmount != null\"> and amount >= :minAmount</if>"
                + "</where> order by id";
        assertTrue(DataServiceDynamicSqlRenderer.isDynamic(template));
        assertEquals("select id, name from orders order by id",
                normalize(DataServiceDynamicSqlRenderer.render(template, new LinkedHashMap<String, Object>())));

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("name", "am");
        params.put("minAmount", 20L);
        assertEquals(
                "select id, name from orders WHERE name like CONCAT('%', :name, '%') and amount >= :minAmount order by id",
                normalize(DataServiceDynamicSqlRenderer.render(template, params)));
    }

    @Test
    void rendersChooseOtherwiseAndTrim() {
        String template = "select id from orders <trim prefix=\"WHERE\" prefixOverrides=\"AND |OR \">"
                + "<choose>"
                + "<when test=\"id != null\">AND id = :id</when>"
                + "<otherwise>AND amount > 0</otherwise>"
                + "</choose>"
                + "</trim>";
        Map<String, Object> params = new HashMap<>();
        params.put("id", 2L);
        assertEquals("select id from orders WHERE id = :id",
                normalize(DataServiceDynamicSqlRenderer.render(template, params)));
        assertEquals("select id from orders WHERE amount > 0",
                normalize(DataServiceDynamicSqlRenderer.render(template, new HashMap<String, Object>())));
    }

    @Test
    void rendersForeachPlaceholdersAndBindsThroughCompiler() {
        String template = "select id, name from orders where id in "
                + "<foreach collection=\"ids\" item=\"item\" open=\"(\" separator=\",\" close=\")\">#{item}</foreach>"
                + " order by id";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("ids", Arrays.asList(1L, 3L, 5L));
        DataServiceSqlCompiler.CompiledSql compiled = compiler.compile(template, params);
        assertTrue(compiled.getSql().contains("id in (?,?,?)"));
        assertEquals(Arrays.asList(1L, 3L, 5L), compiled.getParameters());
    }

    @Test
    void rejectsInvalidTemplatesAndNonSelectDynamicSql() {
        IllegalArgumentException unclosed = assertThrows(IllegalArgumentException.class, () -> compiler
                .compile("select * from orders <if test=\"id != null\">where id = :id", new HashMap<String, Object>()));
        assertTrue(unclosed.getMessage().contains("<if>"));
        assertTrue(unclosed.getMessage().contains("第 1 行"));
        IllegalArgumentException mismatched = assertThrows(IllegalArgumentException.class,
                () -> compiler.compile("select * from orders <where>\n<if test=\"id != null\">and id = :id\n</where>",
                        new HashMap<String, Object>()));
        assertTrue(mismatched.getMessage().contains("</where>"));
        assertTrue(mismatched.getMessage().contains("<if>"));
        assertTrue(mismatched.getMessage().contains("第 3 行"));
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("id", 1L);
        assertThrows(IllegalArgumentException.class, () -> compiler
                .compile("select * from orders <if test=\"id != null\">; delete from orders</if>", params));
        assertFalse(DataServiceDynamicSqlRenderer.isDynamic("select * from orders where amount < :max"));
    }

    private String normalize(String sql) {
        return sql.replaceAll("\\s+", " ").trim();
    }
}
