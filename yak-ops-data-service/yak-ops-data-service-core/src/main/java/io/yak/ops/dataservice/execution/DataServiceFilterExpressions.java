package io.yak.ops.dataservice.execution;

import org.apache.commons.lang3.StringUtils;
import org.springframework.expression.AccessException;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.PropertyAccessor;
import org.springframework.expression.TypedValue;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Parses and evaluates Data Service request filter expressions without arbitrary code execution. */
final class DataServiceFilterExpressions {

    static final String ENGINE_FUNCTION = "FUNCTION";

    static final String ENGINE_SPEL = "SPEL";

    static final Set<String> ENGINES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            ENGINE_FUNCTION, ENGINE_SPEL)));

    static final int MAX_EXPRESSION_LENGTH = 500;

    private static final SpelExpressionParser SPEL_PARSER = new SpelExpressionParser();
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter ISO_DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final Map<String, FunctionDefinition> FUNCTIONS = createFunctions();

    private DataServiceFilterExpressions() {
    }

    static String normalizeEngine(String engine) {
        String normalized = StringUtils.isBlank(engine)
                ? ENGINE_FUNCTION : engine.trim().toUpperCase(Locale.ROOT);
        if (!ENGINES.contains(normalized)) {
            throw new IllegalArgumentException("不支持的过滤器表达式引擎：" + normalized);
        }
        return normalized;
    }

    static ExpressionEvaluator compile(String engine, String expression) {
        if (StringUtils.isBlank(expression)) {
            throw new IllegalArgumentException("过滤器表达式不能为空");
        }
        String text = expression.trim();
        if (text.length() > MAX_EXPRESSION_LENGTH) {
            throw new IllegalArgumentException("过滤器表达式不能超过 " + MAX_EXPRESSION_LENGTH + " 个字符");
        }
        if (ENGINE_SPEL.equals(normalizeEngine(engine))) {
            return compileSpel(text);
        }
        return compileFunction(text);
    }

    static String stringify(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String) {
            return (String) value;
        }
        if (value instanceof BigDecimal) {
            return ((BigDecimal) value).toPlainString();
        }
        if (value instanceof Boolean) {
            return Boolean.TRUE.equals(value) ? "true" : "false";
        }
        return String.valueOf(value);
    }

    private static ExpressionEvaluator compileSpel(String expression) {
        Expression parsed;
        try {
            parsed = SPEL_PARSER.parseExpression(expression);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("SpEL 表达式语法错误：" + message(exception), exception);
        }
        return parameters -> {
            Map<String, String> root = parameters == null
                    ? Collections.<String, String>emptyMap() : parameters;
            SimpleEvaluationContext context = SimpleEvaluationContext
                    .forPropertyAccessors(new SafeMapAccessor())
                    .withRootObject(root)
                    .build();
            try {
                return stringify(parsed.getValue(context));
            } catch (RuntimeException exception) {
                throw new IllegalArgumentException("SpEL 表达式执行失败：" + message(exception), exception);
            }
        };
    }

    private static ExpressionEvaluator compileFunction(String expression) {
        Parser parser = new Parser(expression);
        Node node = parser.parseExpression();
        parser.skipWhitespace();
        if (!parser.isEnd()) {
            throw new IllegalArgumentException(
                    "内置函数表达式存在无法解析的内容，位置 " + parser.position());
        }
        return node::evaluate;
    }

    private static Map<String, FunctionDefinition> createFunctions() {
        Map<String, FunctionDefinition> functions = new HashMap<>();
        functions.put("trim", new FunctionDefinition(1, 1, args -> {
            String value = text(args, 0);
            return value == null ? null : value.trim();
        }));
        functions.put("upper", new FunctionDefinition(1, 1, args -> {
            String value = text(args, 0);
            return value == null ? null : value.toUpperCase(Locale.ROOT);
        }));
        functions.put("lower", new FunctionDefinition(1, 1, args -> {
            String value = text(args, 0);
            return value == null ? null : value.toLowerCase(Locale.ROOT);
        }));
        functions.put("default", new FunctionDefinition(2, 2, args -> {
            Object value = args.get(0);
            return StringUtils.isBlank(text(args, 0)) ? args.get(1) : value;
        }));
        functions.put("coalesce", new FunctionDefinition(1, 20, args -> {
            for (Object value : args) {
                if (StringUtils.isNotBlank(textValue(value))) {
                    return value;
                }
            }
            return null;
        }));
        functions.put("prefix", new FunctionDefinition(2, 2, args -> {
            String value = text(args, 0);
            if (value == null) {
                return null;
            }
            return StringUtils.defaultString(text(args, 1)) + value;
        }));
        functions.put("suffix", new FunctionDefinition(2, 2, args -> {
            String value = text(args, 0);
            if (value == null) {
                return null;
            }
            return value + StringUtils.defaultString(text(args, 1));
        }));
        functions.put("concat", new FunctionDefinition(2, 20, args -> {
            StringBuilder builder = new StringBuilder();
            for (Object value : args) {
                String text = textValue(value);
                if (text != null) {
                    builder.append(text);
                }
            }
            return builder.toString();
        }));
        functions.put("replace", new FunctionDefinition(3, 3, args -> {
            String value = text(args, 0);
            if (value == null) {
                return null;
            }
            return value.replace(StringUtils.defaultString(text(args, 1)),
                    StringUtils.defaultString(text(args, 2)));
        }));
        functions.put("regexreplace", new FunctionDefinition(3, 3, args -> {
            String value = text(args, 0);
            if (value == null) {
                return null;
            }
            String regex = text(args, 1);
            if (StringUtils.isBlank(regex)) {
                throw new IllegalArgumentException("regexReplace 的正则表达式不能为空");
            }
            try {
                return Pattern.compile(regex).matcher(value)
                        .replaceAll(StringUtils.defaultString(text(args, 2)));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("regexReplace 执行失败：" + message(exception), exception);
            }
        }));
        functions.put("substring", new FunctionDefinition(2, 3, args -> {
            String value = text(args, 0);
            if (value == null) {
                return null;
            }
            int start = intValue(args.get(1), "substring 起始位置");
            int end = args.size() == 3 ? intValue(args.get(2), "substring 结束位置") : value.length();
            if (start < 0 || end > value.length() || start > end) {
                throw new IllegalArgumentException("substring 范围超出字符串长度：" + value.length());
            }
            return value.substring(start, end);
        }));
        functions.put("today", new FunctionDefinition(0, 0,
                args -> LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)));
        functions.put("now", new FunctionDefinition(0, 0,
                args -> LocalDateTime.now().format(DATE_TIME_FORMAT)));
        functions.put("formatdate", new FunctionDefinition(2, 2, args -> {
            String value = text(args, 0);
            if (value == null) {
                return null;
            }
            String pattern = text(args, 1);
            return parseDateTime(value).format(formatter(pattern));
        }));
        functions.put("adddays", new FunctionDefinition(2, 3, args -> {
            String value = text(args, 0);
            if (value == null) {
                return null;
            }
            LocalDateTime dateTime = parseDateTime(value).plusDays(intValue(args.get(1), "addDays 天数"));
            String pattern = args.size() == 3 ? text(args, 2)
                    : (value.trim().length() <= 10 ? "yyyy-MM-dd" : "yyyy-MM-dd HH:mm:ss");
            return dateTime.format(formatter(pattern));
        }));
        return Collections.unmodifiableMap(functions);
    }

    private static String text(List<Object> args, int index) {
        return textValue(args.get(index));
    }

    private static String textValue(Object value) {
        return stringify(value);
    }

    private static int intValue(Object value, String name) {
        String text = textValue(value);
        if (StringUtils.isBlank(text)) {
            throw new IllegalArgumentException(name + " 必须是整数");
        }
        try {
            return new BigDecimal(text.trim()).intValueExact();
        } catch (NumberFormatException | ArithmeticException exception) {
            throw new IllegalArgumentException(name + " 必须是整数");
        }
    }

    private static LocalDateTime parseDateTime(String raw) {
        String value = raw.trim();
        try {
            if (value.length() <= 10) {
                return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).atStartOfDay();
            }
            if (value.indexOf('T') > 0) {
                return LocalDateTime.parse(value, ISO_DATE_TIME_FORMAT);
            }
            return LocalDateTime.parse(value, DATE_TIME_FORMAT);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("日期格式不正确：" + raw);
        }
    }

    private static DateTimeFormatter formatter(String pattern) {
        if (StringUtils.isBlank(pattern)) {
            throw new IllegalArgumentException("日期格式不能为空");
        }
        try {
            return DateTimeFormatter.ofPattern(pattern);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("无效的日期格式：" + pattern);
        }
    }

    private static String message(Throwable exception) {
        String message = exception == null ? null : exception.getMessage();
        return StringUtils.isBlank(message) ? "未知错误" : message;
    }

    interface ExpressionEvaluator {

        Object evaluate(Map<String, String> parameters);
    }

    private interface FunctionHandler {

        Object evaluate(List<Object> args);
    }

    /** Read-only Map property accessor that resolves missing keys to null instead of failing. */
    private static final class SafeMapAccessor implements PropertyAccessor {

        @Override
        public Class<?>[] getSpecificTargetClasses() {
            return new Class<?>[]{Map.class};
        }

        @Override
        public boolean canRead(EvaluationContext context, Object target, String name) {
            return target instanceof Map;
        }

        @Override
        public TypedValue read(EvaluationContext context, Object target, String name) {
            return new TypedValue(((Map<?, ?>) target).get(name));
        }

        @Override
        public boolean canWrite(EvaluationContext context, Object target, String name) {
            return false;
        }

        @Override
        public void write(EvaluationContext context, Object target, String name, Object newValue)
                throws AccessException {
            throw new AccessException("SpEL filter context is read-only");
        }
    }

    private static final class FunctionDefinition {

        private final int minArgs;
        private final int maxArgs;
        private final FunctionHandler handler;

        private FunctionDefinition(int minArgs, int maxArgs, FunctionHandler handler) {
            this.minArgs = minArgs;
            this.maxArgs = maxArgs;
            this.handler = handler;
        }

        Object evaluate(String name, List<Object> args) {
            if (args.size() < minArgs || args.size() > maxArgs) {
                String expected = minArgs == maxArgs
                        ? String.valueOf(minArgs) : minArgs + "~" + maxArgs;
                throw new IllegalArgumentException(
                        "函数 " + name + " 需要 " + expected + " 个参数，实际 " + args.size() + " 个");
            }
            try {
                return handler.evaluate(args);
            } catch (IllegalArgumentException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                throw new IllegalArgumentException("函数 " + name + " 执行失败：" + message(exception), exception);
            }
        }
    }

    private interface Node {

        Object evaluate(Map<String, String> parameters);
    }

    private static final class LiteralNode implements Node {

        private final Object value;

        private LiteralNode(Object value) {
            this.value = value;
        }

        @Override
        public Object evaluate(Map<String, String> parameters) {
            return value;
        }
    }

    private static final class VariableNode implements Node {

        private final String name;

        private VariableNode(String name) {
            this.name = name;
        }

        @Override
        public Object evaluate(Map<String, String> parameters) {
            return parameters == null ? null : parameters.get(name);
        }
    }

    private static final class FunctionNode implements Node {

        private final String name;
        private final FunctionDefinition definition;
        private final List<Node> arguments;

        private FunctionNode(String name, FunctionDefinition definition, List<Node> arguments) {
            this.name = name;
            this.definition = definition;
            this.arguments = arguments;
        }

        @Override
        public Object evaluate(Map<String, String> parameters) {
            List<Object> values = new ArrayList<>(arguments.size());
            for (Node argument : arguments) {
                values.add(argument.evaluate(parameters));
            }
            return definition.evaluate(name, values);
        }
    }

    private static final class Parser {

        private final String source;
        private int position;

        private Parser(String source) {
            this.source = source;
        }

        private Node parseExpression() {
            skipWhitespace();
            if (isEnd()) {
                throw error("表达式不完整");
            }
            char current = peek();
            if (current == '(') {
                position++;
                Node inner = parseExpression();
                skipWhitespace();
                expect(')');
                return inner;
            }
            if (current == '\'' || current == '"') {
                return new LiteralNode(readString(current));
            }
            if (Character.isDigit(current) || (current == '-' && position + 1 < source.length()
                    && Character.isDigit(source.charAt(position + 1)))) {
                return new LiteralNode(readNumber());
            }
            if (isIdentifierStart(current)) {
                String identifier = readIdentifier();
                skipWhitespace();
                if (!isEnd() && peek() == '(') {
                    position++;
                    return function(identifier, parseArguments());
                }
                if ("null".equalsIgnoreCase(identifier)) {
                    return new LiteralNode(null);
                }
                if ("true".equalsIgnoreCase(identifier)) {
                    return new LiteralNode(Boolean.TRUE);
                }
                if ("false".equalsIgnoreCase(identifier)) {
                    return new LiteralNode(Boolean.FALSE);
                }
                return new VariableNode(identifier);
            }
            throw error("无法识别的字符 '" + current + "'");
        }

        private Node function(String rawName, List<Node> arguments) {
            String name = rawName.toLowerCase(Locale.ROOT);
            FunctionDefinition definition = FUNCTIONS.get(name);
            if (definition == null) {
                throw error("不支持的函数：" + rawName);
            }
            if (arguments.size() < definition.minArgs || arguments.size() > definition.maxArgs) {
                String expected = definition.minArgs == definition.maxArgs
                        ? String.valueOf(definition.minArgs)
                        : definition.minArgs + "~" + definition.maxArgs;
                throw error("函数 " + rawName + " 需要 " + expected + " 个参数，实际 "
                        + arguments.size() + " 个");
            }
            validateLiteralArguments(name, arguments);
            return new FunctionNode(name, definition, arguments);
        }

        private void validateLiteralArguments(String name, List<Node> arguments) {
            if ("regexreplace".equals(name) && arguments.get(1) instanceof LiteralNode) {
                String regex = textValue(((LiteralNode) arguments.get(1)).value);
                if (StringUtils.isNotBlank(regex)) {
                    try {
                        Pattern.compile(regex);
                    } catch (PatternSyntaxException exception) {
                        throw error("regexReplace 正则表达式无效：" + exception.getDescription());
                    }
                }
            }
            if ("formatdate".equals(name) && arguments.get(1) instanceof LiteralNode) {
                String pattern = textValue(((LiteralNode) arguments.get(1)).value);
                if (StringUtils.isNotBlank(pattern)) {
                    try {
                        DateTimeFormatter.ofPattern(pattern);
                    } catch (IllegalArgumentException exception) {
                        throw error("formatDate 日期格式无效：" + pattern);
                    }
                }
            }
            if ("adddays".equals(name) && arguments.size() == 3
                    && arguments.get(2) instanceof LiteralNode) {
                String pattern = textValue(((LiteralNode) arguments.get(2)).value);
                if (StringUtils.isNotBlank(pattern)) {
                    try {
                        DateTimeFormatter.ofPattern(pattern);
                    } catch (IllegalArgumentException exception) {
                        throw error("addDays 日期格式无效：" + pattern);
                    }
                }
            }
        }

        private List<Node> parseArguments() {
            skipWhitespace();
            List<Node> arguments = new ArrayList<>();
            if (!isEnd() && peek() == ')') {
                position++;
                return arguments;
            }
            while (true) {
                arguments.add(parseExpression());
                skipWhitespace();
                if (isEnd()) {
                    throw error("缺少右括号 ')'");
                }
                char separator = source.charAt(position++);
                if (separator == ',') {
                    skipWhitespace();
                    continue;
                }
                if (separator == ')') {
                    return arguments;
                }
                throw error("函数参数之间需要逗号分隔");
            }
        }

        private String readString(char quote) {
            position++;
            StringBuilder builder = new StringBuilder();
            while (!isEnd()) {
                char current = source.charAt(position++);
                if (current == quote) {
                    return builder.toString();
                }
                if (current == '\\') {
                    if (isEnd()) {
                        throw error("字符串转义不完整");
                    }
                    char escaped = source.charAt(position++);
                    if (escaped == 'n') {
                        builder.append('\n');
                    } else if (escaped == 't') {
                        builder.append('\t');
                    } else if (escaped == 'r') {
                        builder.append('\r');
                    } else if (escaped == '\\' || escaped == '\'' || escaped == '"') {
                        builder.append(escaped);
                    } else {
                        builder.append('\\').append(escaped);
                    }
                    continue;
                }
                builder.append(current);
            }
            throw error("字符串未闭合");
        }

        private BigDecimal readNumber() {
            int start = position;
            if (source.charAt(position) == '-') {
                position++;
            }
            while (!isEnd() && Character.isDigit(source.charAt(position))) {
                position++;
            }
            if (!isEnd() && source.charAt(position) == '.') {
                position++;
                if (isEnd() || !Character.isDigit(source.charAt(position))) {
                    throw error("数字格式不正确");
                }
                while (!isEnd() && Character.isDigit(source.charAt(position))) {
                    position++;
                }
            }
            try {
                return new BigDecimal(source.substring(start, position));
            } catch (NumberFormatException exception) {
                throw error("数字格式不正确");
            }
        }

        private String readIdentifier() {
            int start = position;
            while (!isEnd() && isIdentifierPart(source.charAt(position))) {
                position++;
            }
            return source.substring(start, position);
        }

        private void expect(char expected) {
            if (isEnd() || source.charAt(position) != expected) {
                throw error("缺少 '" + expected + "'");
            }
            position++;
        }

        private void skipWhitespace() {
            while (!isEnd() && Character.isWhitespace(source.charAt(position))) {
                position++;
            }
        }

        private boolean isEnd() {
            return position >= source.length();
        }

        private char peek() {
            return source.charAt(position);
        }

        private boolean isIdentifierStart(char value) {
            return Character.isLetter(value) || value == '_';
        }

        private boolean isIdentifierPart(char value) {
            return Character.isLetterOrDigit(value) || value == '_';
        }

        private int position() {
            return position;
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + "（位置 " + position + "）");
        }
    }
}
