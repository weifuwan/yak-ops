package io.yak.ops.meta.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import lombok.Value;

/** 保留每一级的原始名称，名称中的点号不参与层级解析。 */
@Value
public class Namespace {

    List<String> levels;

    private Namespace(List<String> levels) {
        levels.forEach(Namespace::requireName);
        this.levels = Collections.unmodifiableList(new ArrayList<>(levels));
    }

    public static Namespace of(String... levels) {
        return new Namespace(Arrays.asList(levels));
    }

    public Namespace child(String level) {
        List<String> nested = new ArrayList<>(levels);
        nested.add(level);
        return new Namespace(nested);
    }

    public NameIdentifier asIdentifier() {
        String name = last();
        return NameIdentifier.of(new Namespace(levels.subList(0, levels.size() - 1)), name);
    }

    public String last() {
        if (levels.isEmpty()) {
            throw new IllegalArgumentException("缺少命名空间");
        }
        return levels.get(levels.size() - 1);
    }

    static String requireName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("元数据对象名称不能为空");
        }
        return name;
    }
}
