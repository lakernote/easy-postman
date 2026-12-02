package com.laker.postman.util;

import lombok.experimental.UtilityClass;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import java.io.Writer;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 展示专用 JSON 输出：给界面、日志等“人看”的场景使用。
 * <p>
 * 与 {@link JsonUtil}（存储/解析）严格分开，避免展示策略影响落盘内容。这里允许：
 * 小数按十进制输出（不退化为 {@code 2.7766937924E8}）、保留小数末尾零（{@code 1.2300}）。
 * 对极端量级（如 {@code 1E+400}）仍退回 E 记法，避免展开成几百位数字。
 * </p>
 */
@UtilityClass
public class JsonDisplayUtil {

    /**
     * 十进制展示；量级过于极端时退回 {@link BigDecimal#toString()}，
     * 避免 {@code 1E+400} 这类值被展开成几百位数字。
     */
    private static String plainNumber(BigDecimal value) {
        int scale = value.scale();
        return scale < -20 || scale > 40 ? value.toString() : value.toPlainString();
    }

    private static final class PlainDecimalSerializer extends ValueSerializer<BigDecimal> {
        @Override
        public void serialize(BigDecimal value, JsonGenerator gen, SerializationContext ctxt) {
            gen.writeNumber(plainNumber(value));
        }
    }

    /**
     * {@code Double} 单独处理：{@link Double#toString()} 在 |x| ≥ 1e7 或 &lt; 1e-3 时改用科学计数法，
     * 这里转成十进制文本写入，写出的仍是同一个数值。
     */
    private static final class PlainDoubleSerializer extends ValueSerializer<Double> {
        @Override
        public void serialize(Double value, JsonGenerator gen, SerializationContext ctxt) {
            if (value == null || !Double.isFinite(value)) {
                gen.writeString(String.valueOf(value));
                return;
            }
            gen.writeNumber(plainNumber(BigDecimal.valueOf(value)));
        }
    }

    private static final class PlainFloatSerializer extends ValueSerializer<Float> {
        @Override
        public void serialize(Float value, JsonGenerator gen, SerializationContext ctxt) {
            if (value == null || !Float.isFinite(value)) {
                gen.writeString(String.valueOf(value));
                return;
            }
            gen.writeNumber(plainNumber(new BigDecimal(Float.toString(value))));
        }
    }

    private static final SimpleModule PLAIN_NUMBER_MODULE = new SimpleModule("display-plain-numbers")
            .addSerializer(BigDecimal.class, new PlainDecimalSerializer())
            .addSerializer(Double.class, new PlainDoubleSerializer())
            .addSerializer(Float.class, new PlainFloatSerializer());

    /**
     * 展示专用 mapper：读取时小数保留为 BigDecimal，写出时不改写记法。
     * 注释支持、缩进格式均继承自 {@link JsonUtil#storageMapper()}，保证展示与存储的排版一致。
     */
    private static final JsonMapper DISPLAY_MAPPER = JsonUtil.storageMapper().rebuild()
            // 读入时小数保留为 BigDecimal，避免先降级为 double 丢精度
            .enable(JsonNodeFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .addModule(PLAIN_NUMBER_MODULE)
            .build();

    /** 展示 mapper，供同包的 JSONPath 等工具复用同一套数值策略。 */
    static JsonMapper displayMapper() {
        return DISPLAY_MAPPER;
    }

    /**
     * 把对象（Map/List/POJO/JsonNode 均可）输出为展示用 JSON 文本。
     * 只用于界面与日志，<b>不要</b>用它写持久化文件。
     */
    public static String pretty(Object value) {
        return DISPLAY_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(toPlainValue(value));
    }

    /**
     * 把 JSON 文本格式化为展示用 JSON 文本；带注释（JSON5/JSONC）的输入会保留注释。
     *
     * @throws tools.jackson.core.JacksonException 输入不是合法 JSON 时抛出
     */
    public static String pretty(String json) {
        // 先解析校验：非法 JSON 抛 JacksonException，与旧实现一致；树读法可保留小数末尾零（1.2300）
        JsonNode rootNode = DISPLAY_MAPPER.readTree(json);
        if (containsJsonComment(json)) {
            return formatJsonWithComments(json);
        }
        return DISPLAY_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(toPlainValue(rootNode));
    }

    /**
     * 流式输出展示用 JSON（如 JSONPath 结果、带大小上限的写出）。
     */
    static void prettyWriter(Writer writer, Object value) {
        DISPLAY_MAPPER.writerWithDefaultPrettyPrinter().writeValue(writer, toPlainValue(value));
    }

    /**
     * JsonNode 树里的小数在写出时不受自定义序列化器约束（{@code DecimalNode} 自带实现），
     * 统一先转成普通 Map/List/BigDecimal，保证树、对象、JSONPath 结果共用同一套数字规则。
     */
    private static Object toPlainValue(Object value) {
        return value instanceof JsonNode node ? DISPLAY_MAPPER.convertValue(node, Object.class) : value;
    }

    private static boolean containsJsonComment(String json) {
        if (json == null || json.length() < 2) {
            return false;
        }

        boolean inString = false;
        boolean escaping = false;
        for (int i = 0; i < json.length(); i++) {
            char current = json.charAt(i);
            if (inString) {
                if (escaping) {
                    escaping = false;
                } else if (current == '\\') {
                    escaping = true;
                } else if (current == '"') {
                    inString = false;
                }
                continue;
            }

            if (current == '"') {
                inString = true;
                continue;
            }
            if (current == '/' && i + 1 < json.length()) {
                char next = json.charAt(i + 1);
                if (next == '/' || next == '*') {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 保留注释的排版：Jackson 读取时会丢弃注释，因此这里按 token 重排，缩进规则与
     * {@link JsonUtil#storageMapper()} 的美化格式保持一致。
     */
    private static String formatJsonWithComments(String json) {
        List<JsonFormatToken> tokens = tokenizeJsonWithComments(json);
        StringBuilder formatted = new StringBuilder(json.length());
        int indentLevel = 0;
        boolean atLineStart = true;

        for (int i = 0; i < tokens.size(); i++) {
            JsonFormatToken token = tokens.get(i);
            JsonFormatToken previous = i > 0 ? tokens.get(i - 1) : null;
            JsonFormatToken next = i + 1 < tokens.size() ? tokens.get(i + 1) : null;
            switch (token.type()) {
                case OPEN_OBJECT, OPEN_ARRAY -> {
                    atLineStart = appendIndentIfNeeded(formatted, indentLevel, atLineStart);
                    formatted.append(token.text());
                    atLineStart = false;
                    indentLevel++;
                    if (isMatchingClose(token, next)) {
                        continue;
                    }
                    if (isLineCommentOnSameLine(token, next)) {
                        formatted.append(' ');
                    } else {
                        atLineStart = appendNewLine(formatted);
                    }
                }
                case CLOSE_OBJECT, CLOSE_ARRAY -> {
                    indentLevel = Math.max(0, indentLevel - 1);
                    if (!isMatchingClose(previous, token) && !atLineStart) {
                        atLineStart = appendNewLine(formatted);
                    }
                    atLineStart = appendIndentIfNeeded(formatted, indentLevel, atLineStart);
                    formatted.append(token.text());
                    atLineStart = false;
                }
                case COLON -> {
                    formatted.append(": ");
                    atLineStart = false;
                }
                case COMMA -> {
                    atLineStart = appendIndentIfNeeded(formatted, indentLevel, atLineStart);
                    formatted.append(',');
                    atLineStart = false;
                    if (isLineCommentOnSameLine(token, next)) {
                        formatted.append(' ');
                    } else {
                        atLineStart = appendNewLine(formatted);
                    }
                }
                case LINE_COMMENT -> {
                    atLineStart = appendIndentIfNeeded(formatted, indentLevel, atLineStart);
                    appendSpaceIfNeeded(formatted);
                    formatted.append(token.text().trim());
                    atLineStart = appendNewLine(formatted);
                }
                case BLOCK_COMMENT -> atLineStart = appendBlockComment(formatted, token.text(), indentLevel, atLineStart);
                case VALUE -> {
                    atLineStart = appendIndentIfNeeded(formatted, indentLevel, atLineStart);
                    formatted.append(token.text());
                    atLineStart = false;
                }
            }
        }

        trimTrailingNewLines(formatted);
        return formatted.toString();
    }

    private static boolean isMatchingClose(JsonFormatToken token, JsonFormatToken next) {
        return next != null
                && ((token.type() == JsonFormatTokenType.OPEN_OBJECT && next.type() == JsonFormatTokenType.CLOSE_OBJECT)
                || (token.type() == JsonFormatTokenType.OPEN_ARRAY && next.type() == JsonFormatTokenType.CLOSE_ARRAY));
    }

    private static boolean isLineCommentOnSameLine(JsonFormatToken token, JsonFormatToken next) {
        return next != null
                && next.type() == JsonFormatTokenType.LINE_COMMENT
                && token.endLine() == next.startLine();
    }

    private static boolean appendIndentIfNeeded(StringBuilder formatted, int indentLevel, boolean atLineStart) {
        if (!atLineStart) {
            return false;
        }
        formatted.append(JsonUtil.indentUnit().repeat(Math.max(0, indentLevel)));
        return false;
    }

    private static boolean appendNewLine(StringBuilder formatted) {
        trimTrailingSpaces(formatted);
        if (formatted.length() == 0 || formatted.charAt(formatted.length() - 1) != '\n') {
            formatted.append('\n');
        }
        return true;
    }

    private static void appendSpaceIfNeeded(StringBuilder formatted) {
        if (formatted.length() == 0) {
            return;
        }
        char last = formatted.charAt(formatted.length() - 1);
        if (!Character.isWhitespace(last)) {
            formatted.append(' ');
        }
    }

    private static boolean appendBlockComment(StringBuilder formatted, String comment, int indentLevel, boolean atLineStart) {
        boolean standalone = atLineStart;
        if (comment.indexOf('\n') >= 0 || comment.indexOf('\r') >= 0) {
            if (!atLineStart) {
                atLineStart = appendNewLine(formatted);
            }
            String normalized = comment.replace("\r\n", "\n").replace('\r', '\n');
            String[] lines = normalized.split("\n", -1);
            for (String line : lines) {
                if (line.isEmpty()) {
                    continue;
                }
                appendIndentIfNeeded(formatted, indentLevel, true);
                formatted.append(line.stripLeading());
                atLineStart = appendNewLine(formatted);
            }
            return atLineStart;
        }

        atLineStart = appendIndentIfNeeded(formatted, indentLevel, atLineStart);
        appendSpaceIfNeeded(formatted);
        formatted.append(comment.trim());
        if (standalone) {
            return appendNewLine(formatted);
        }
        return false;
    }

    private static void trimTrailingSpaces(StringBuilder formatted) {
        while (formatted.length() > 0) {
            char last = formatted.charAt(formatted.length() - 1);
            if (last != ' ' && last != '\t') {
                return;
            }
            formatted.deleteCharAt(formatted.length() - 1);
        }
    }

    private static void trimTrailingNewLines(StringBuilder formatted) {
        while (formatted.length() > 0) {
            char last = formatted.charAt(formatted.length() - 1);
            if (last != '\n' && last != '\r') {
                return;
            }
            formatted.deleteCharAt(formatted.length() - 1);
        }
    }

    private static List<JsonFormatToken> tokenizeJsonWithComments(String json) {
        List<JsonFormatToken> tokens = new ArrayList<>();
        int line = 1;
        int index = 0;
        while (index < json.length()) {
            char current = json.charAt(index);
            if (Character.isWhitespace(current)) {
                if (current == '\r') {
                    if (index + 1 < json.length() && json.charAt(index + 1) == '\n') {
                        index++;
                    }
                    line++;
                } else if (current == '\n') {
                    line++;
                }
                index++;
                continue;
            }

            int startLine = line;
            switch (current) {
                case '{' -> {
                    tokens.add(new JsonFormatToken(JsonFormatTokenType.OPEN_OBJECT, "{", startLine, startLine));
                    index++;
                }
                case '}' -> {
                    tokens.add(new JsonFormatToken(JsonFormatTokenType.CLOSE_OBJECT, "}", startLine, startLine));
                    index++;
                }
                case '[' -> {
                    tokens.add(new JsonFormatToken(JsonFormatTokenType.OPEN_ARRAY, "[", startLine, startLine));
                    index++;
                }
                case ']' -> {
                    tokens.add(new JsonFormatToken(JsonFormatTokenType.CLOSE_ARRAY, "]", startLine, startLine));
                    index++;
                }
                case ':' -> {
                    tokens.add(new JsonFormatToken(JsonFormatTokenType.COLON, ":", startLine, startLine));
                    index++;
                }
                case ',' -> {
                    tokens.add(new JsonFormatToken(JsonFormatTokenType.COMMA, ",", startLine, startLine));
                    index++;
                }
                case '"' -> {
                    TokenReadResult result = readJsonString(json, index, line);
                    tokens.add(new JsonFormatToken(JsonFormatTokenType.VALUE, result.text(), startLine, result.endLine()));
                    index = result.nextIndex();
                    line = result.endLine();
                }
                case '/' -> {
                    if (index + 1 < json.length() && json.charAt(index + 1) == '/') {
                        TokenReadResult result = readLineComment(json, index, line);
                        tokens.add(new JsonFormatToken(JsonFormatTokenType.LINE_COMMENT, result.text(), startLine, result.endLine()));
                        index = result.nextIndex();
                    } else if (index + 1 < json.length() && json.charAt(index + 1) == '*') {
                        TokenReadResult result = readBlockComment(json, index, line);
                        tokens.add(new JsonFormatToken(JsonFormatTokenType.BLOCK_COMMENT, result.text(), startLine, result.endLine()));
                        index = result.nextIndex();
                        line = result.endLine();
                    } else {
                        TokenReadResult result = readJsonLiteral(json, index, line);
                        tokens.add(new JsonFormatToken(JsonFormatTokenType.VALUE, result.text(), startLine, result.endLine()));
                        index = result.nextIndex();
                    }
                }
                default -> {
                    TokenReadResult result = readJsonLiteral(json, index, line);
                    tokens.add(new JsonFormatToken(JsonFormatTokenType.VALUE, result.text(), startLine, result.endLine()));
                    index = result.nextIndex();
                }
            }
        }
        return tokens;
    }

    private static TokenReadResult readJsonString(String json, int startIndex, int startLine) {
        boolean escaping = false;
        int line = startLine;
        int index = startIndex + 1;
        while (index < json.length()) {
            char current = json.charAt(index);
            if (current == '\r') {
                if (index + 1 < json.length() && json.charAt(index + 1) == '\n') {
                    index++;
                }
                line++;
            } else if (current == '\n') {
                line++;
            }

            if (escaping) {
                escaping = false;
            } else if (current == '\\') {
                escaping = true;
            } else if (current == '"') {
                index++;
                break;
            }
            index++;
        }
        return new TokenReadResult(json.substring(startIndex, index), index, line);
    }

    private static TokenReadResult readLineComment(String json, int startIndex, int startLine) {
        int index = startIndex + 2;
        while (index < json.length() && json.charAt(index) != '\n' && json.charAt(index) != '\r') {
            index++;
        }
        return new TokenReadResult(json.substring(startIndex, index), index, startLine);
    }

    private static TokenReadResult readBlockComment(String json, int startIndex, int startLine) {
        int line = startLine;
        int index = startIndex + 2;
        while (index < json.length()) {
            char current = json.charAt(index);
            if (current == '\r') {
                if (index + 1 < json.length() && json.charAt(index + 1) == '\n') {
                    index++;
                }
                line++;
            } else if (current == '\n') {
                line++;
            }
            if (current == '*' && index + 1 < json.length() && json.charAt(index + 1) == '/') {
                index += 2;
                break;
            }
            index++;
        }
        return new TokenReadResult(json.substring(startIndex, index), index, line);
    }

    private static TokenReadResult readJsonLiteral(String json, int startIndex, int startLine) {
        int index = startIndex;
        while (index < json.length()) {
            char current = json.charAt(index);
            if (Character.isWhitespace(current)
                    || current == '{'
                    || current == '}'
                    || current == '['
                    || current == ']'
                    || current == ':'
                    || current == ','
                    || current == '"'
                    || (current == '/' && index + 1 < json.length()
                    && (json.charAt(index + 1) == '/' || json.charAt(index + 1) == '*'))) {
                break;
            }
            index++;
        }
        return new TokenReadResult(json.substring(startIndex, index), index, startLine);
    }

    private enum JsonFormatTokenType {
        OPEN_OBJECT,
        CLOSE_OBJECT,
        OPEN_ARRAY,
        CLOSE_ARRAY,
        COLON,
        COMMA,
        LINE_COMMENT,
        BLOCK_COMMENT,
        VALUE
    }

    private record JsonFormatToken(JsonFormatTokenType type, String text, int startLine, int endLine) {
    }

    private record TokenReadResult(String text, int nextIndex, int endLine) {
    }

}
