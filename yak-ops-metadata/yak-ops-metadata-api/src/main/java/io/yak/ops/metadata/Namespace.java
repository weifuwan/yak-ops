package io.yak.ops.metadata;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Immutable, project-scoped path. Names are indivisible, including embedded dots. */
public final class Namespace {

    private final long projectCode;
    private final long dataSourceId;
    private final List<Level> levels;

    private Namespace(long projectCode, long dataSourceId, List<Level> levels) {
        this.projectCode = projectCode;
        this.dataSourceId = dataSourceId;
        this.levels = Collections.unmodifiableList(levels);
    }

    public static Namespace root(long projectCode, long dataSourceId) {
        return new Namespace(projectCode, dataSourceId, Collections.emptyList());
    }

    public Namespace child(NamespaceLevel type, String name) {
        List<Level> path = new ArrayList<>(levels);
        path.add(new Level(type, name));
        return new Namespace(projectCode, dataSourceId, path);
    }

    public long projectCode() {
        return projectCode;
    }

    public long dataSourceId() {
        return dataSourceId;
    }

    public List<Level> levels() {
        return levels;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Namespace)) {
            return false;
        }
        Namespace that = (Namespace) other;
        return projectCode == that.projectCode && dataSourceId == that.dataSourceId && levels.equals(that.levels);
    }

    @Override
    public int hashCode() {
        return Objects.hash(projectCode, dataSourceId, levels);
    }

    public static final class Level {

        private final NamespaceLevel type;
        private final String name;

        private Level(NamespaceLevel type, String name) {
            this.type = Objects.requireNonNull(type, "type");
            this.name = NameIdentifier.requireName(name);
        }

        public NamespaceLevel type() {
            return type;
        }

        public String name() {
            return name;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Level)) {
                return false;
            }
            Level that = (Level) other;
            return type == that.type && name.equals(that.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, name);
        }
    }
}
