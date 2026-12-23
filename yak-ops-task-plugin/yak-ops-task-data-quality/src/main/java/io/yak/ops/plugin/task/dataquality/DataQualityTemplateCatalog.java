package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityThresholdLevel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Built-in V1 quality rule template catalog shared by API validation and Worker execution. */
public final class DataQualityTemplateCatalog {

    private static final List<Template> TEMPLATES;
    private static final Map<String, Template> BY_CODE;
    private static final Set<String> HISTORICAL_BASELINE_TEMPLATES = new HashSet<>(Arrays.asList(
            "TABLE_ROW_COUNT_FIXED", "TABLE_ROW_COUNT_GT_ZERO",
            "COLUMN_NULL_COUNT_FIXED", "COLUMN_NULL_COUNT_ZERO",
            "COLUMN_DUPLICATE_COUNT_FIXED", "COLUMN_DUPLICATE_COUNT_ZERO",
            "COLUMN_UNIQUE_COUNT_FIXED"));

    static {
        List<Template> list = new ArrayList<>();
        list.add(tableCount("TABLE_ROW_COUNT_FIXED", "表行数-固定值", "表行数", "表行数。"));
        list.add(tableCount("TABLE_ROW_COUNT_GT_ZERO", "表行数-大于0", "表行数", "表行数大于0的校验。"));
        list.add(columnCount("COLUMN_NULL_COUNT_FIXED", "空值行数-固定值", "空值校验",
                DataQualityQualityDimension.COMPLETENESS, "取该字段的空值数与固定值进行比较。", "条"));
        list.add(columnCount("COLUMN_NULL_COUNT_ZERO", "空值行数-必须为0", "空值校验",
                DataQualityQualityDimension.COMPLETENESS, "字段空值行数必须为0。", "条"));
        list.add(columnCount("COLUMN_DUPLICATE_COUNT_FIXED", "重复值行数-固定值", "重复值校验",
                DataQualityQualityDimension.UNIQUENESS,
                "总行数减去去重后的个数，即字段重复值的个数。重复值个数与固定值进行比较。", "条"));
        list.add(columnCount("COLUMN_DUPLICATE_COUNT_ZERO", "重复值行数-必须为0", "重复值校验",
                DataQualityQualityDimension.UNIQUENESS, "字段重复值行数必须为0。", "条"));
        list.add(new Template("COLUMN_NULL_RATIO_FIXED", "空值占比-固定值", "空值校验",
                DataQualityQualityDimension.COMPLETENESS, DataQualityRuleScope.COLUMN,
                "统计字段空值行数占总行数的比例，返回值范围为 0-1（0.1 表示 10%），与固定阈值比较。",
                null, Collections.emptyList(), countThresholds()));
        list.add(new Template("COLUMN_DUPLICATE_RATIO_FIXED", "重复值占比-固定值", "重复值校验",
                DataQualityQualityDimension.UNIQUENESS, DataQualityRuleScope.COLUMN,
                "统计字段重复值行数占非空行数的比例，返回值范围为 0-1（0.1 表示 10%），与固定阈值比较。",
                null, Collections.emptyList(), countThresholds()));
        list.add(new Template("COLUMN_UNIQUE_COUNT_FIXED", "唯一值个数-固定值", "唯一性校验",
                DataQualityQualityDimension.UNIQUENESS, DataQualityRuleScope.COLUMN,
                "统计字段非空值去重后的个数，与固定阈值比较。", "个",
                Collections.emptyList(), tableThresholds()));
        list.add(new Template("COLUMN_SUM_FIXED", "字段汇总值-固定值", "指标统计",
                DataQualityQualityDimension.ACCURACY, DataQualityRuleScope.COLUMN,
                "统计字段非空值的汇总值，与固定阈值比较，需选择数值类型字段。", null,
                Collections.emptyList(), tableThresholds()));
        list.add(new Template("COLUMN_AVG_FIXED", "字段平均值-固定值", "指标统计",
                DataQualityQualityDimension.ACCURACY, DataQualityRuleScope.COLUMN,
                "统计字段非空值的平均值，与固定阈值比较，需选择数值类型字段。", null,
                Collections.emptyList(), tableThresholds()));
        list.add(new Template("COLUMN_RANGE_CHECK", "数值范围校验", "值域与枚举",
                DataQualityQualityDimension.VALIDITY, DataQualityRuleScope.COLUMN,
                "校验字段非空值是否位于指定数值范围内。", "条",
                Arrays.asList(
                        new Param("min", "最小值", ParamType.NUMBER, true, "请输入最小值", null),
                        new Param("max", "最大值", ParamType.NUMBER, true, "请输入最大值", null)),
                countThresholds()));
        list.add(new Template("COLUMN_ENUM_CHECK", "枚举值校验", "值域与枚举",
                DataQualityQualityDimension.ACCURACY, DataQualityRuleScope.COLUMN,
                "校验字段非空值是否属于指定枚举值集合。", "条",
                Collections.singletonList(
                        new Param("enumValues", "枚举值", ParamType.ENUM_VALUES, true, "输入枚举值", null)),
                countThresholds()));
        list.add(new Template("COLUMN_REGEX_CHECK", "正则表达式校验", "值域与枚举",
                DataQualityQualityDimension.VALIDITY, DataQualityRuleScope.COLUMN,
                "校验字段非空值是否匹配指定正则表达式，统计不匹配行数。仅支持字符串类型字段；"
                        + "支持 MySQL、PostgreSQL、Doris、StarRocks、OceanBase、H2、Redshift。",
                "条",
                Collections.singletonList(
                        new Param("pattern", "正则表达式", ParamType.TEXT, true, "例如 ^[A-Z0-9_-]+$", null)),
                countThresholds()));
        list.add(new Template("COLUMN_FRESHNESS_MINUTES", "数据新鲜度-分钟", "时效性校验",
                DataQualityQualityDimension.TIMELINESS, DataQualityRuleScope.COLUMN,
                "计算数据库当前时间与字段最大值相差的分钟数，需选择日期时间类型字段；空表或字段全为空时返回校验失败。"
                        + "以数据库当前时间为基准，请确保数据库时区与业务时区一致。",
                "分钟", Collections.emptyList(),
                Arrays.asList(
                        new ThresholdDefault(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE,
                                "1440"),
                        new ThresholdDefault(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT,
                                "1440"))));
        list.add(new Template("CUSTOM_SQL", "自定义SQL", "自定义",
                DataQualityQualityDimension.CUSTOM, DataQualityRuleScope.TABLE,
                "执行只读 SELECT 查询，以第一行第一列数值作为指标。", null,
                Collections.singletonList(
                        new Param("sql", "SQL", ParamType.SQL, true, "请输入只读 SELECT 查询", null)),
                Arrays.asList(
                        new ThresholdDefault(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                        new ThresholdDefault(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0"))));
        list.add(new Template("TABLE_ROW_COUNT_COMPARE_DIFF", "表行数-对比差值", "对比校验",
                DataQualityQualityDimension.ACCURACY, DataQualityRuleScope.TABLE,
                "目标表行数减去对比数据集行数，对比数据集需在质量监控中配置且与目标模型同数据源。", null,
                Collections.singletonList(
                        new Param("compareDatasetName", "对比数据集", ParamType.TEXT, true,
                                "填写监控中配置的对比数据集名称", null)),
                countThresholds()));
        list.add(new Template("TABLE_ROW_COUNT_COMPARE_RATIO", "表行数-对比比率", "对比校验",
                DataQualityQualityDimension.ACCURACY, DataQualityRuleScope.TABLE,
                "计算（目标表行数 - 对比数据集行数）/ 对比数据集行数，对比行数为 0 时校验失败；"
                        + "对比数据集需在质量监控中配置且与目标模型同数据源。",
                null,
                Collections.singletonList(
                        new Param("compareDatasetName", "对比数据集", ParamType.TEXT, true,
                                "填写监控中配置的对比数据集名称", null)),
                countThresholds()));
        TEMPLATES = Collections.unmodifiableList(list);
        Map<String, Template> map = new LinkedHashMap<>();
        for (Template template : TEMPLATES) {
            map.put(template.getCode(), template);
        }
        BY_CODE = Collections.unmodifiableMap(map);
    }

    private DataQualityTemplateCatalog() {
    }

    public static List<Template> list() {
        return TEMPLATES;
    }

    public static Template get(String code) {
        return code == null ? null : BY_CODE.get(code.trim().toUpperCase());
    }

    public static boolean supportsHistoricalBaseline(String code) {
        return code != null && HISTORICAL_BASELINE_TEMPLATES.contains(code.trim().toUpperCase());
    }

    private static Template tableCount(String code, String name, String category, String description) {
        return new Template(code, name, category, DataQualityQualityDimension.TIMELINESS,
                DataQualityRuleScope.TABLE, description, "行", Collections.emptyList(),
                tableThresholds());
    }

    private static Template columnCount(String code, String name, String category,
                                        DataQualityQualityDimension dimension, String description, String unit) {
        return new Template(code, name, category, dimension, DataQualityRuleScope.COLUMN,
                description, unit, Collections.emptyList(), countThresholds());
    }

    private static List<ThresholdDefault> tableThresholds() {
        return Arrays.asList(
                new ThresholdDefault(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.GT, "0"),
                new ThresholdDefault(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.LTE, "0"));
    }

    private static List<ThresholdDefault> countThresholds() {
        return Arrays.asList(
                new ThresholdDefault(DataQualityThresholdLevel.NORMAL, DataQualityComparisonOperator.LTE, "0"),
                new ThresholdDefault(DataQualityThresholdLevel.RED, DataQualityComparisonOperator.GT, "0"));
    }

    public enum ParamType {
        TEXT,
        NUMBER,
        ENUM_VALUES,
        SQL
    }

    public static class Template {

        private final String code;
        private final String name;
        private final String category;
        private final DataQualityQualityDimension dimension;
        private final DataQualityRuleScope scope;
        private final String description;
        private final String unit;
        private final List<Param> params;
        private final List<ThresholdDefault> defaultThresholds;

        Template(String code, String name, String category, DataQualityQualityDimension dimension,
                 DataQualityRuleScope scope, String description, String unit, List<Param> params,
                 List<ThresholdDefault> defaultThresholds) {
            this.code = code;
            this.name = name;
            this.category = category;
            this.dimension = dimension;
            this.scope = scope;
            this.description = description;
            this.unit = unit;
            this.params = params;
            this.defaultThresholds = defaultThresholds;
        }

        public String getCode() {
            return code;
        }

        public String getName() {
            return name;
        }

        public String getCategory() {
            return category;
        }

        public DataQualityQualityDimension getDimension() {
            return dimension;
        }

        public DataQualityRuleScope getScope() {
            return scope;
        }

        public String getDescription() {
            return description;
        }

        public String getUnit() {
            return unit;
        }

        public List<Param> getParams() {
            return params;
        }

        public List<ThresholdDefault> getDefaultThresholds() {
            return defaultThresholds;
        }

        public List<DataQualityThresholdLevel> getThresholdLevels() {
            List<DataQualityThresholdLevel> levels = new ArrayList<>();
            for (ThresholdDefault item : defaultThresholds) {
                levels.add(item.getLevel());
            }
            return levels;
        }

        public boolean isSupportsHistoricalBaseline() {
            return HISTORICAL_BASELINE_TEMPLATES.contains(code);
        }
    }

    public static class Param {

        private final String key;
        private final String label;
        private final ParamType type;
        private final boolean required;
        private final String placeholder;
        private final String defaultValue;

        public Param(String key, String label, ParamType type, boolean required,
                     String placeholder, String defaultValue) {
            this.key = key;
            this.label = label;
            this.type = type;
            this.required = required;
            this.placeholder = placeholder;
            this.defaultValue = defaultValue;
        }

        public String getKey() {
            return key;
        }

        public String getLabel() {
            return label;
        }

        public ParamType getType() {
            return type;
        }

        public boolean isRequired() {
            return required;
        }

        public String getPlaceholder() {
            return placeholder;
        }

        public String getDefaultValue() {
            return defaultValue;
        }
    }

    public static class ThresholdDefault {

        private final DataQualityThresholdLevel level;
        private final DataQualityComparisonOperator operator;
        private final String value;

        public ThresholdDefault(DataQualityThresholdLevel level, DataQualityComparisonOperator operator,
                                String value) {
            this.level = level;
            this.operator = operator;
            this.value = value;
        }

        public DataQualityThresholdLevel getLevel() {
            return level;
        }

        public DataQualityComparisonOperator getOperator() {
            return operator;
        }

        public String getValue() {
            return value;
        }
    }
}
