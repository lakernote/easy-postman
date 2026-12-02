package com.laker.postman.util;

import cn.hutool.core.text.CharSequenceUtil;
import lombok.experimental.UtilityClass;
import tools.jackson.core.JacksonException;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.core.util.Separators;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * JSON 存储与解析入口：负责落盘、传输、结构比较等“机器语义”。
 * <p>
 * 展示相关的输出（十进制记法、保留小数末尾零、注释排版）请使用 {@link JsonDisplayUtil}，
 * 两者不能互相顶替：把展示策略带进落盘会改变用户文件内容。
 * </p>
 */
@UtilityClass
public class JsonUtil {
    /**
     * 4 个空格缩进，属性名后不加空格，属性值前加空格；支持解析带注释的 JSON（JSON5）。
     */
    private static final DefaultIndenter DEFAULT_INDENTER = new DefaultIndenter("    ", "\n");
    private static final DefaultPrettyPrinter DEFAULT_PRETTY_PRINTER = new DefaultPrettyPrinter(
            Separators.createDefaultInstance().withObjectNameValueSpacing(Separators.Spacing.AFTER))
            .withObjectIndenter(DEFAULT_INDENTER)
            .withArrayIndenter(DEFAULT_INDENTER);

    /**
     * 存储/解析专用 mapper：不做任何数值记法改写，落盘内容与改造前逐字节一致。
     */
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder()
            .configure(JsonReadFeature.ALLOW_JAVA_COMMENTS, true)
            .defaultPrettyPrinter(DEFAULT_PRETTY_PRINTER)
            .build();

    /** 存储 mapper，供同包工具（JSONPath、展示工具）派生各自的专用配置。 */
    static JsonMapper storageMapper() {
        return JSON_MAPPER;
    }

    /** 缩进单位，展示输出复用同一套排版规则。 */
    static String indentUnit() {
        return DEFAULT_INDENTER.getIndent();
    }

    /**
     * 创建 ObjectNode
     *
     * @return ObjectNode
     */
    public static ObjectNode createJsonNode() {
        return JSON_MAPPER.createObjectNode();
    }

    /**
     * 创建 ArrayNode
     *
     * @return ArrayNode
     */
    public static ArrayNode createArrayNode() {
        return JSON_MAPPER.createArrayNode();
    }

    /**
     * 对象转紧凑 json（落盘、传输、比较用）
     *
     * @param object 待转换的对象
     * @return json
     */
    public static String toJson(Object object) {
        return JSON_MAPPER.writeValueAsString(object);
    }

    /**
     * @deprecated 名字无法表达“紧凑”语义，改用 {@link #toJson(Object)}。
     */
    @Deprecated(since = "6.4.0", forRemoval = true)
    public static String toJsonStr(Object object) {
        return toJson(object);
    }

    /**
     * 对象转美化 json（落盘用）：只调整排版，不改变数值记法。
     *
     * @param object 待转换的对象
     * @return json
     */
    public static String toPrettyJson(Object object) {
        return JSON_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(object);
    }

    /**
     * 将普通文本转成可嵌入 JSON 字符串内容的转义文本，不包含外层双引号
     *
     * @param text 原始文本
     * @return 转义后的文本内容
     */
    public static String escapeJsonStringContent(String text) {
        if (text == null) {
            return null;
        }
        String json = JSON_MAPPER.writeValueAsString(text);
        return json.length() >= 2 ? json.substring(1, json.length() - 1) : json;
    }

    /**
     * 对 JSON 字符串内容做单层反转义，不要求包含外层双引号
     *
     * @param text 被转义的文本内容
     * @return 反转义后的文本
     */
    public static String unescapeJsonStringContent(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }

        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch != '\\' || i == text.length() - 1) {
                sb.append(ch);
                continue;
            }

            char next = text.charAt(++i);
            switch (next) {
                case '"':
                    sb.append('"');
                    break;
                case '\\':
                    sb.append('\\');
                    break;
                case '/':
                    sb.append('/');
                    break;
                case 'b':
                    sb.append('\b');
                    break;
                case 'f':
                    sb.append('\f');
                    break;
                case 'n':
                    sb.append('\n');
                    break;
                case 'r':
                    sb.append('\r');
                    break;
                case 't':
                    sb.append('\t');
                    break;
                case 'u':
                    if (i + 4 < text.length()) {
                        String hex = text.substring(i + 1, i + 5);
                        try {
                            sb.append((char) Integer.parseInt(hex, 16));
                            i += 4;
                            break;
                        } catch (NumberFormatException ignored) {
                            // 保留原样
                        }
                    }
                    sb.append('\\').append('u');
                    break;
                default:
                    sb.append('\\').append(next);
                    break;
            }
        }
        return sb.toString();
    }

    /**
     * @deprecated 展示语义已拆到 {@link JsonDisplayUtil#pretty(String)}。
     */
    @Deprecated(since = "6.4.0", forRemoval = true)
    public static String toJsonPrettyStr(String json) {
        return JsonDisplayUtil.pretty(json);
    }

    /**
     * @deprecated 展示语义已拆到 {@link JsonDisplayUtil#pretty(Object)}，存储语义用 {@link #toPrettyJson(Object)}。
     */
    @Deprecated(since = "6.4.0", forRemoval = true)
    public static String toJsonPrettyStr(Object object) {
        return toPrettyJson(object);
    }

    /**
     * 清理 json 注释（去除注释后返回纯 JSON）
     *
     * @param json 待清理的 json
     * @return 清理后的 json
     */
    public static String cleanJsonComments(String json) {
        return JSON_MAPPER.readTree(json).toString();
    }


    /**
     * 判断字符串是否为有效的 JSON（支持带注释的 JSON5）
     *
     * @param json 待判断的字符串
     * @return 是否为有效的 JSON/JSON5
     */
    public static boolean isTypeJSON(String json) {
        if (CharSequenceUtil.isBlank(json)) return false;
        try {
            JsonNode rootNode = JSON_MAPPER.readTree(json);
            // 严格校验：只有是JSON对象或JSON数组时才返回true
            return rootNode.isObject() || rootNode.isArray();
        } catch (JacksonException e) {
            return false;
        }
    }

    /**
     * Compares JSON objects or arrays by structure, ignoring object field order and formatting.
     */
    public static boolean isStructurallyEqual(String left, String right) {
        if (CharSequenceUtil.isBlank(left) || CharSequenceUtil.isBlank(right)) return false;
        try {
            JsonNode leftNode = JSON_MAPPER.readTree(left);
            JsonNode rightNode = JSON_MAPPER.readTree(right);
            boolean structured = (leftNode.isObject() || leftNode.isArray())
                    && (rightNode.isObject() || rightNode.isArray());
            return structured && leftNode.equals(rightNode);
        } catch (JacksonException exception) {
            return false;
        }
    }

    /**
     * 读取 json
     *
     * @param json 待读取的 json
     * @return JsonNode
     */
    public static JsonNode readTree(String json) {
        return JSON_MAPPER.readTree(json);
    }

    /**
     * 深度拷贝
     *
     * @param object 待拷贝的对象
     * @param clazz  目标对象类型
     * @param <T>    目标对象类型
     * @return 拷贝后的对象
     */
    public static <T> T deepCopy(T object, Class<T> clazz) {
        if (object == null) {
            return null;
        }
        return JSON_MAPPER.readValue(JSON_MAPPER.writeValueAsBytes(object), clazz);
    }

    /**
     * 类型转换
     *
     * @param fromValue   来源对象
     * @param toValueType 转换的类型
     * @param <T>         泛型标记
     * @return 转换结果
     */
    public static <T> T convertValue(Object fromValue, Class<T> toValueType) {
        return JSON_MAPPER.convertValue(fromValue, toValueType);
    }

}
