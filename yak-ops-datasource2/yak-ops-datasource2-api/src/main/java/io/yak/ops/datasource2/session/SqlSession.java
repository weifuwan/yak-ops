package io.yak.ops.datasource2.session;

import java.util.List;
import java.util.Map;

public interface SqlSession extends DataSourceSession {

    List<Map<String, Object>> query(String sql, List<?> parameters);

    long executeUpdate(String sql, List<?> parameters);
}
