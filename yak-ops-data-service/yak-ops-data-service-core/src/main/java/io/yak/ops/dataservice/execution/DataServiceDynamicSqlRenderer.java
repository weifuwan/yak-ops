package io.yak.ops.dataservice.execution;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Renders MyBatis-style dynamic SQL tags ({@code if/choose/where/trim/foreach}) without XML dependencies. */
public final class DataServiceDynamicSqlRenderer {

    private static final Set<String> TAGS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "if", "choose", "when", "otherwise", "where", "trim", "foreach")));
    private static final Pattern ATTR_PATTERN = Pattern.compile(
            "([A-Za-z_][A-Za-z0-9_-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
    private static final Pattern COMPARISON_PATTERN = Pattern.compile(
            "^([A-Za-z_][A-Za-z0-9_.]*(?:\\(\\))?)\\s*(==|!=|>=|<=|>|<)\\s*(.+)$");
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile(
            "#\\{\\s*([A-Za-z_][A-Za-z0-9_]*)(?:\\.([A-Za-z_][A-Za-z0-9_]*))?\\s*}");
    private static final Pattern FOREACH_COLLECTION_PATTERN = Pattern.compile(
            "<foreach\\b[^>]*\\bcollection\\s*=\\s*[\"']([A-Za-z_][A-Za-z0-9_]*)[\"']",
            Pattern.CASE_INSENSITIVE);

    private DataServiceDynamicSqlRenderer() {
    }

    public static boolean isDynamic(String sql) {
        if (sql == null) {
            return false;
        }
        int index = 0;
        while ((index = sql.indexOf('<', index)) >= 0) {
            Tag tag = tryParseTag(sql, index);
            if (tag != null) {
                return true;
            }
            index++;
        }
        return false;
    }

    public static List<String> parameterNames(String sql) {
        List<String> result = new ArrayList<>();
        if (sql == null) {
            return result;
        }
        Matcher matcher = FOREACH_COLLECTION_PATTERN.matcher(sql);
        while (matcher.find()) {
            String name = matcher.group(1);
            if (!result.contains(name)) {
                result.add(name);
            }
        }
        return result;
    }

    public static void validateTemplate(String sql) {
        if (sql == null) {
            return;
        }
        parseNodes(sql, new Cursor(0), null);
    }

    public static String render(String template, Map<String, Object> parameters) {
        if (template == null) {
            return "";
        }
        Map<String, Object> values = parameters == null
                ? new LinkedHashMap<String, Object>()
                : parameters;
        List<Node> nodes = parseNodes(template, new Cursor(0), null);
        RenderContext context = new RenderContext(values, new AtomicInteger());
        StringBuilder output = new StringBuilder(template.length());
        for (Node node : nodes) {
            node.render(context, output);
        }
        return output.toString();
    }

    private static List<Node> parseNodes(String template, Cursor cursor, Set<String> stopTags) {
        List<Node> nodes = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        while (cursor.index < template.length()) {
            int lt = template.indexOf('<', cursor.index);
            if (lt < 0) {
                text.append(template, cursor.index, template.length());
                cursor.index = template.length();
                break;
            }
            if (lt > cursor.index) {
                text.append(template, cursor.index, lt);
            }
            Tag tag = tryParseTag(template, lt);
            if (tag == null) {
                text.append('<');
                cursor.index = lt + 1;
                continue;
            }
            if (text.length() > 0) {
                nodes.add(new TextNode(text.toString()));
                text.setLength(0);
            }
            if (tag.closing) {
                if (stopTags == null || !stopTags.contains(tag.name)) {
                    String message = "动态 SQL 存在未匹配的结束标签：</" + tag.name + ">（第 "
                            + lineNumber(template, lt) + " 行）";
                    if (stopTags != null && !stopTags.isEmpty()) {
                        message += "；当前未闭合的标签：<" + stopTags.iterator().next() + ">";
                    }
                    throw new IllegalArgumentException(message);
                }
                cursor.index = tag.end;
                return nodes;
            }
            cursor.index = tag.end;
            nodes.add(parseElement(template, cursor, tag));
        }
        if (text.length() > 0) {
            nodes.add(new TextNode(text.toString()));
        }
        if (stopTags != null) {
            throw new IllegalArgumentException("动态 SQL 的 <" + stopTags.iterator().next()
                    + "> 标签未闭合（第 " + lineNumber(template, cursor.index) + " 行）");
        }
        return nodes;
    }

    private static int lineNumber(String text, int position) {
        int line = 1;
        int limit = Math.min(Math.max(0, position), text.length());
        for (int i = 0; i < limit; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    private static Node parseElement(String template, Cursor cursor, Tag opening) {
        if ("choose".equals(opening.name)) {
            return parseChoose(template, cursor, opening);
        }
        Set<String> stop = Collections.singleton(opening.name);
        List<Node> children = parseNodes(template, cursor, stop);
        if ("if".equals(opening.name)) {
            String test = opening.attributes.get("test");
            if (isBlank(test)) {
                throw new IllegalArgumentException("动态 SQL 的 <if> 标签缺少 test 属性");
            }
            return new IfNode(test, children);
        }
        if ("where".equals(opening.name)) {
            return new WhereNode(children);
        }
        if ("trim".equals(opening.name)) {
            return new TrimNode(opening.attributes, children);
        }
        if ("foreach".equals(opening.name)) {
            String collection = opening.attributes.get("collection");
            String item = opening.attributes.get("item");
            if (isBlank(collection) || isBlank(item)) {
                throw new IllegalArgumentException("动态 SQL 的 <foreach> 标签需要 collection 和 item 属性");
            }
            return new ForeachNode(collection.trim(), item.trim(),
                    opening.attributes.get("index"),
                    defaultString(opening.attributes.get("open")),
                    defaultString(opening.attributes.get("separator"), ","),
                    defaultString(opening.attributes.get("close")),
                    children);
        }
        throw new IllegalArgumentException("不支持的动态 SQL 标签：" + opening.name);
    }

    private static Node parseChoose(String template, Cursor cursor, Tag opening) {
        List<WhenNode> branches = new ArrayList<>();
        List<Node> otherwise = null;
        while (true) {
            skipWhitespace(template, cursor);
            if (cursor.index >= template.length()) {
                throw new IllegalArgumentException("动态 SQL 的 <choose> 标签未闭合");
            }
            Tag next = tryParseTag(template, cursor.index);
            if (next == null) {
                throw new IllegalArgumentException("动态 SQL 的 <choose> 标签内只能包含 <when>/<otherwise>");
            }
            if (next.closing) {
                if (!"choose".equals(next.name)) {
                    throw new IllegalArgumentException("动态 SQL 的 <choose> 标签闭合不正确：</" + next.name + ">");
                }
                if (branches.isEmpty() && otherwise == null) {
                    throw new IllegalArgumentException("动态 SQL 的 <choose> 至少需要一个 <when> 或 <otherwise>");
                }
                cursor.index = next.end;
                return new ChooseNode(branches, otherwise);
            }
            if ("when".equals(next.name)) {
                String test = next.attributes.get("test");
                if (isBlank(test)) {
                    throw new IllegalArgumentException("动态 SQL 的 <when> 标签缺少 test 属性");
                }
                cursor.index = next.end;
                List<Node> children = parseNodes(template, cursor, Collections.singleton("when"));
                branches.add(new WhenNode(test, children));
                continue;
            }
            if ("otherwise".equals(next.name)) {
                if (otherwise != null) {
                    throw new IllegalArgumentException("动态 SQL 的 <choose> 只能包含一个 <otherwise>");
                }
                cursor.index = next.end;
                otherwise = parseNodes(template, cursor, Collections.singleton("otherwise"));
                continue;
            }
            throw new IllegalArgumentException("动态 SQL 的 <choose> 标签内不支持：" + next.name);
        }
    }

    private static void skipWhitespace(String template, Cursor cursor) {
        while (cursor.index < template.length() && Character.isWhitespace(template.charAt(cursor.index))) {
            cursor.index++;
        }
    }

    private static Tag tryParseTag(String sql, int lt) {
        int index = lt + 1;
        if (index >= sql.length()) {
            return null;
        }
        boolean closing = false;
        if (sql.charAt(index) == '/') {
            closing = true;
            index++;
        }
        int nameStart = index;
        while (index < sql.length() && Character.isLetter(sql.charAt(index))) {
            index++;
        }
        if (index == nameStart) {
            return null;
        }
        String name = sql.substring(nameStart, index).toLowerCase(Locale.ROOT);
        if (!TAGS.contains(name)) {
            return null;
        }
        if (index < sql.length()) {
            char boundary = sql.charAt(index);
            if (!Character.isWhitespace(boundary) && boundary != '>' && boundary != '/') {
                return null;
            }
        }
        if (closing) {
            while (index < sql.length() && Character.isWhitespace(sql.charAt(index))) {
                index++;
            }
            if (index >= sql.length() || sql.charAt(index) != '>') {
                throw new IllegalArgumentException("动态 SQL 结束标签格式错误：</" + name + ">");
            }
            return new Tag(name, true, Collections.<String, String>emptyMap(), index + 1);
        }
        int end = findTagEnd(sql, index);
        if (end < 0) {
            throw new IllegalArgumentException("动态 SQL 标签未闭合：<" + name + ">");
        }
        String attrText = sql.substring(index, end);
        boolean selfClosing = attrText.endsWith("/");
        if (selfClosing) {
            attrText = attrText.substring(0, attrText.length() - 1);
        }
        Map<String, String> attributes = parseAttributes(attrText, name);
        if (selfClosing) {
            // All supported tags require closing forms; allow self-closing only for empty tags.
            return new Tag(name, false, attributes, end + 1);
        }
        return new Tag(name, false, attributes, end + 1);
    }

    private static int findTagEnd(String sql, int from) {
        char quote = 0;
        for (int i = from; i < sql.length(); i++) {
            char current = sql.charAt(i);
            if (quote != 0) {
                if (current == quote) {
                    quote = 0;
                }
                continue;
            }
            if (current == '\'' || current == '"') {
                quote = current;
                continue;
            }
            if (current == '>') {
                return i;
            }
        }
        return -1;
    }

    private static Map<String, String> parseAttributes(String raw, String tagName) {
        Map<String, String> attributes = new LinkedHashMap<>();
        String remaining = raw.trim();
        Matcher matcher = ATTR_PATTERN.matcher(remaining);
        int lastEnd = 0;
        while (matcher.find()) {
            String prefix = remaining.substring(lastEnd, matcher.start()).trim();
            if (!prefix.isEmpty()) {
                throw new IllegalArgumentException("动态 SQL 的 <" + tagName + "> 属性格式错误：" + prefix);
            }
            String key = matcher.group(1);
            String value = matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
            attributes.put(key, value);
            lastEnd = matcher.end();
        }
        if (!remaining.substring(lastEnd).trim().isEmpty()) {
            throw new IllegalArgumentException("动态 SQL 的 <" + tagName + "> 属性格式错误");
        }
        return attributes;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String defaultString(String value) {
        return value == null ? "" : value;
    }

    private static String defaultString(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static final class Cursor {

        private int index;

        private Cursor(int index) {
            this.index = index;
        }
    }

    private static final class Tag {

        private final String name;
        private final boolean closing;
        private final Map<String, String> attributes;
        private final int end;

        private Tag(String name, boolean closing, Map<String, String> attributes, int end) {
            this.name = name;
            this.closing = closing;
            this.attributes = attributes;
            this.end = end;
        }
    }

    private interface Node {

        void render(RenderContext context, StringBuilder output);
    }

    private static final class TextNode implements Node {

        private final String text;

        private TextNode(String text) {
            this.text = text;
        }

        @Override
        public void render(RenderContext context, StringBuilder output) {
            if (context.foreachBindings.isEmpty()) {
                output.append(text);
                return;
            }
            Matcher matcher = PLACEHOLDER_PATTERN.matcher(text);
            int last = 0;
            while (matcher.find()) {
                String item = matcher.group(1);
                Binding binding = context.foreachBindings.get(item);
                if (binding == null) {
                    continue;
                }
                output.append(text, last, matcher.start());
                Object value = matcher.group(2) == null
                        ? binding.value
                        : property(binding.value, matcher.group(2));
                String parameterName = "__dyn_" + context.sequence.incrementAndGet();
                context.values.put(parameterName, value);
                output.append(':').append(parameterName);
                last = matcher.end();
            }
            output.append(text, last, text.length());
        }
    }

    private static final class IfNode implements Node {

        private final String test;
        private final List<Node> children;

        private IfNode(String test, List<Node> children) {
            this.test = test;
            this.children = children;
        }

        @Override
        public void render(RenderContext context, StringBuilder output) {
            if (context.evaluate(test)) {
                renderChildren(children, context, output);
            }
        }
    }

    private static final class WhenNode {

        private final String test;
        private final List<Node> children;

        private WhenNode(String test, List<Node> children) {
            this.test = test;
            this.children = children;
        }
    }

    private static final class ChooseNode implements Node {

        private final List<WhenNode> branches;
        private final List<Node> otherwise;

        private ChooseNode(List<WhenNode> branches, List<Node> otherwise) {
            this.branches = branches;
            this.otherwise = otherwise;
        }

        @Override
        public void render(RenderContext context, StringBuilder output) {
            for (WhenNode branch : branches) {
                if (context.evaluate(branch.test)) {
                    renderChildren(branch.children, context, output);
                    return;
                }
            }
            if (otherwise != null) {
                renderChildren(otherwise, context, output);
            }
        }
    }

    private static final class WhereNode implements Node {

        private final List<Node> children;

        private WhereNode(List<Node> children) {
            this.children = children;
        }

        @Override
        public void render(RenderContext context, StringBuilder output) {
            String rendered = renderToString(children, context).trim();
            if (rendered.isEmpty()) {
                return;
            }
            rendered = rendered.replaceFirst("(?i)^(and|or)\\b\\s*", "");
            if (rendered.isEmpty()) {
                return;
            }
            output.append("WHERE ").append(rendered);
        }
    }

    private static final class TrimNode implements Node {

        private final Map<String, String> attributes;
        private final List<Node> children;

        private TrimNode(Map<String, String> attributes, List<Node> children) {
            this.attributes = attributes;
            this.children = children;
        }

        @Override
        public void render(RenderContext context, StringBuilder output) {
            String rendered = stripOverrides(renderToString(children, context).trim(),
                    attributes.get("prefixOverrides"), true);
            rendered = stripOverrides(rendered,
                    attributes.get("suffixOverrides"), false);
            if (rendered.isEmpty()) {
                return;
            }
            String prefix = defaultString(attributes.get("prefix"));
            output.append(prefix);
            if (!prefix.isEmpty() && !Character.isWhitespace(prefix.charAt(prefix.length() - 1))) {
                output.append(' ');
            }
            output.append(rendered).append(defaultString(attributes.get("suffix")));
        }
    }

    private static String stripOverrides(String value, String overrides, boolean prefix) {
        if (overrides == null || overrides.trim().isEmpty()) {
            return value;
        }
        String result = value;
        for (String part : overrides.split("\\|")) {
            String override = part.trim();
            if (override.isEmpty()) {
                continue;
            }
            if (prefix) {
                if (result.toLowerCase(Locale.ROOT).startsWith(override.toLowerCase(Locale.ROOT))) {
                    result = result.substring(override.length()).trim();
                }
            } else if (result.toLowerCase(Locale.ROOT).endsWith(override.toLowerCase(Locale.ROOT))) {
                result = result.substring(0, result.length() - override.length()).trim();
            }
        }
        return result;
    }

    private static final class ForeachNode implements Node {

        private final String collection;
        private final String item;
        private final String index;
        private final String open;
        private final String separator;
        private final String close;
        private final List<Node> children;

        private ForeachNode(String collection, String item, String index, String open,
                            String separator, String close, List<Node> children) {
            this.collection = collection;
            this.item = item;
            this.index = index;
            this.open = open;
            this.separator = separator;
            this.close = close;
            this.children = children;
        }

        @Override
        public void render(RenderContext context, StringBuilder output) {
            Object raw = context.resolve(collection);
            List<Object> elements = elements(raw);
            if (elements.isEmpty()) {
                return;
            }
            List<String> parts = new ArrayList<>();
            Binding previousItem = context.foreachBindings.get(item);
            Binding previousIndex = index == null ? null : context.foreachBindings.get(index);
            try {
                for (int i = 0; i < elements.size(); i++) {
                    context.foreachBindings.put(item, new Binding(elements.get(i)));
                    if (index != null) {
                        context.foreachBindings.put(index, new Binding((long) i));
                    }
                    parts.add(renderToString(children, context));
                }
            } finally {
                if (previousItem == null) {
                    context.foreachBindings.remove(item);
                } else {
                    context.foreachBindings.put(item, previousItem);
                }
                if (index != null) {
                    if (previousIndex == null) {
                        context.foreachBindings.remove(index);
                    } else {
                        context.foreachBindings.put(index, previousIndex);
                    }
                }
            }
            output.append(open);
            for (int i = 0; i < parts.size(); i++) {
                if (i > 0) {
                    output.append(separator);
                }
                output.append(parts.get(i));
            }
            output.append(close);
        }

        @SuppressWarnings("unchecked")
        private List<Object> elements(Object raw) {
            if (raw == null) {
                return Collections.emptyList();
            }
            if (raw instanceof Collection) {
                return new ArrayList<>((Collection<Object>) raw);
            }
            if (raw.getClass().isArray()) {
                int length = Array.getLength(raw);
                List<Object> result = new ArrayList<>(length);
                for (int i = 0; i < length; i++) {
                    result.add(Array.get(raw, i));
                }
                return result;
            }
            if (raw instanceof String) {
                String value = ((String) raw).trim();
                if (value.isEmpty()) {
                    return Collections.emptyList();
                }
                List<Object> result = new ArrayList<>();
                for (String part : value.split(",")) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        result.add(trimmed);
                    }
                }
                return result;
            }
            return Collections.singletonList(raw);
        }
    }

    private static void renderChildren(List<Node> nodes, RenderContext context, StringBuilder output) {
        for (Node node : nodes) {
            node.render(context, output);
        }
    }

    private static String renderToString(List<Node> nodes, RenderContext context) {
        StringBuilder output = new StringBuilder();
        renderChildren(nodes, context, output);
        return output.toString();
    }

    private static Object property(Object value, String property) {
        if (value instanceof Map) {
            return ((Map<?, ?>) value).get(property);
        }
        return null;
    }

    private static final class Binding {

        private final Object value;

        private Binding(Object value) {
            this.value = value;
        }
    }

    private static final class RenderContext {

        private final Map<String, Object> values;
        private final Map<String, Binding> foreachBindings = new LinkedHashMap<>();
        private final AtomicInteger sequence;

        private RenderContext(Map<String, Object> values, AtomicInteger sequence) {
            this.values = values;
            this.sequence = sequence;
        }

        private boolean evaluate(String expression) {
            return evaluateExpression(expression == null ? "" : expression.trim());
        }

        private boolean evaluateExpression(String expression) {
            String text = stripOuterParentheses(expression.trim());
            if (text.isEmpty()) {
                return false;
            }
            int orIndex = findTopLevel(text, "||", "or");
            if (orIndex >= 0) {
                String left = text.substring(0, orIndex);
                String right = text.substring(orIndex + operatorLength(text, orIndex));
                return evaluateExpression(left) || evaluateExpression(right);
            }
            int andIndex = findTopLevel(text, "&&", "and");
            if (andIndex >= 0) {
                String left = text.substring(0, andIndex);
                String right = text.substring(andIndex + operatorLength(text, andIndex));
                return evaluateExpression(left) && evaluateExpression(right);
            }
            if (text.startsWith("!") || text.toLowerCase(Locale.ROOT).startsWith("not ")) {
                String inner = text.startsWith("!") ? text.substring(1)
                        : text.substring(4);
                return !evaluateExpression(inner.trim());
            }
            Matcher comparison = COMPARISON_PATTERN.matcher(text);
            if (comparison.matches()) {
                Object leftValue = resolve(comparison.group(1));
                Object rightValue = literalOrValue(comparison.group(3).trim());
                return compare(comparison.group(2), leftValue, rightValue);
            }
            return truthy(resolve(text));
        }

        private Object literalOrValue(String raw) {
            if ("null".equals(raw)) {
                return null;
            }
            if ("true".equalsIgnoreCase(raw)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(raw)) {
                return Boolean.FALSE;
            }
            if ((raw.startsWith("'") && raw.endsWith("'") && raw.length() >= 2)
                    || (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2)) {
                return raw.substring(1, raw.length() - 1);
            }
            if (raw.matches("-?\\d+(\\.\\d+)?")) {
                return new BigDecimal(raw);
            }
            if (raw.matches("[A-Za-z_][A-Za-z0-9_.]*(?:\\(\\))?")) {
                return resolve(raw);
            }
            return raw;
        }

        private Object resolve(String path) {
            String expression = path.trim();
            if (expression.isEmpty()) {
                return null;
            }
            if (expression.endsWith("()")) {
                expression = expression.substring(0, expression.length() - 2);
            }
            String[] segments = expression.split("\\.");
            Object current;
            int start;
            Binding binding = foreachBindings.get(segments[0]);
            if (binding != null) {
                current = binding.value;
                start = 1;
            } else if ("length".equals(segments[0]) && segments.length == 1 && !values.containsKey("length")) {
                return null;
            } else {
                current = values.get(segments[0]);
                start = 1;
            }
            for (int i = start; i < segments.length; i++) {
                String segment = segments[i];
                if ("length".equals(segment) || "size".equals(segment)) {
                    return sizeOf(current);
                }
                current = property(current, segment);
            }
            return current;
        }

        private int sizeOf(Object value) {
            if (value == null) {
                return 0;
            }
            if (value instanceof CharSequence) {
                return ((CharSequence) value).length();
            }
            if (value instanceof Collection) {
                return ((Collection<?>) value).size();
            }
            if (value.getClass().isArray()) {
                return Array.getLength(value);
            }
            return 0;
        }

        private boolean compare(String operator, Object left, Object right) {
            if ("==".equals(operator)) {
                return equalsValue(left, right);
            }
            if ("!=".equals(operator)) {
                return !equalsValue(left, right);
            }
            if (left == null || right == null) {
                return false;
            }
            int result;
            if (left instanceof Number || right instanceof Number) {
                BigDecimal leftNumber = decimal(left);
                BigDecimal rightNumber = decimal(right);
                if (leftNumber == null || rightNumber == null) {
                    return false;
                }
                result = leftNumber.compareTo(rightNumber);
            } else if (left instanceof Boolean || right instanceof Boolean) {
                result = Boolean.compare(truthy(left), truthy(right));
            } else {
                result = String.valueOf(left).compareTo(String.valueOf(right));
            }
            if (">".equals(operator)) {
                return result > 0;
            }
            if (">=".equals(operator)) {
                return result >= 0;
            }
            if ("<".equals(operator)) {
                return result < 0;
            }
            return result <= 0;
        }

        private boolean equalsValue(Object left, Object right) {
            if (left == null || right == null) {
                return left == right;
            }
            if (left instanceof Number || right instanceof Number) {
                BigDecimal leftNumber = decimal(left);
                BigDecimal rightNumber = decimal(right);
                if (leftNumber != null && rightNumber != null) {
                    return leftNumber.compareTo(rightNumber) == 0;
                }
            }
            return String.valueOf(left).equals(String.valueOf(right));
        }

        private BigDecimal decimal(Object value) {
            if (value instanceof BigDecimal) {
                return (BigDecimal) value;
            }
            try {
                return new BigDecimal(String.valueOf(value));
            } catch (NumberFormatException exception) {
                return null;
            }
        }

        private boolean truthy(Object value) {
            if (value == null) {
                return false;
            }
            if (value instanceof Boolean) {
                return (Boolean) value;
            }
            if (value instanceof CharSequence) {
                return ((CharSequence) value).length() > 0;
            }
            if (value instanceof Collection) {
                return !((Collection<?>) value).isEmpty();
            }
            if (value.getClass().isArray()) {
                return Array.getLength(value) > 0;
            }
            if (value instanceof Number) {
                return decimal(value) != null && decimal(value).compareTo(BigDecimal.ZERO) != 0;
            }
            return true;
        }

        private String stripOuterParentheses(String text) {
            String result = text;
            while (result.startsWith("(") && result.endsWith(")")
                    && balanced(result.substring(1, result.length() - 1))) {
                result = result.substring(1, result.length() - 1).trim();
            }
            return result;
        }

        private boolean balanced(String text) {
            int depth = 0;
            char quote = 0;
            for (int i = 0; i < text.length(); i++) {
                char current = text.charAt(i);
                if (quote != 0) {
                    if (current == quote) {
                        quote = 0;
                    }
                    continue;
                }
                if (current == '\'' || current == '"') {
                    quote = current;
                } else if (current == '(') {
                    depth++;
                } else if (current == ')') {
                    depth--;
                    if (depth < 0) {
                        return false;
                    }
                }
            }
            return depth == 0;
        }

        private int findTopLevel(String text, String symbolic, String word) {
            int depth = 0;
            char quote = 0;
            for (int i = 0; i < text.length(); i++) {
                char current = text.charAt(i);
                if (quote != 0) {
                    if (current == quote) {
                        quote = 0;
                    }
                    continue;
                }
                if (current == '\'' || current == '"') {
                    quote = current;
                    continue;
                }
                if (current == '(') {
                    depth++;
                    continue;
                }
                if (current == ')') {
                    depth--;
                    continue;
                }
                if (depth != 0) {
                    continue;
                }
                if (symbolic != null && text.startsWith(symbolic, i)) {
                    return i;
                }
                if (word != null && i + word.length() <= text.length()
                        && text.regionMatches(true, i, word, 0, word.length())
                        && (i == 0 || !isIdentifierChar(text.charAt(i - 1)))
                        && (i + word.length() == text.length()
                                || !isIdentifierChar(text.charAt(i + word.length())))) {
                    return i;
                }
            }
            return -1;
        }

        private int operatorLength(String text, int index) {
            if (text.startsWith("&&", index) || text.startsWith("||", index)) {
                return 2;
            }
            return text.regionMatches(true, index, "and", 0, 3) ? 3 : 2;
        }

        private boolean isIdentifierChar(char value) {
            return Character.isLetterOrDigit(value) || value == '_';
        }
    }
}
