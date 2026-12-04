package com.laker.postman.util;

import org.testng.annotations.Test;
import tools.jackson.core.JacksonException;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

public class JsonUtilTest {

    @Test(description = "JSON 格式化应保留 JSON5/JSONC 风格注释")
    public void prettyPrintShouldPreserveJsonComments() {
        String formatted = JsonUtil.toJsonPrettyStr("""
                {
                  // request metadata
                  "url": "https://example.com/api", // keep inline
                  "nested": {
                    "enabled": true // keep tail
                  }
                }""");

        assertEquals(formatted, """
                {
                    // request metadata
                    "url": "https://example.com/api", // keep inline
                    "nested": {
                        "enabled": true // keep tail
                    }
                }""");
    }

    @Test(description = "URL 字符串里的双斜杠不应被误认为注释")
    public void prettyPrintShouldNotTreatUrlStringAsComment() {
        String formatted = JsonUtil.toJsonPrettyStr("""
                {"url":"https://example.com/a//b"}""");

        assertEquals(formatted, """
                {
                    "url": "https://example.com/a//b"
                }""");
    }

    @Test
    public void prettyPrintShouldPreserveOriginalNumberText() {
        String formatted = JsonUtil.toJsonPrettyStr("""
                {"amount":277669379.24,"small":0.0000001234,"scale":1.2300,"negativeZero":-0.00,"huge":1e10000}""");

        assertEquals(formatted, """
                {
                    "amount": 277669379.24,
                    "small": 0.0000001234,
                    "scale": 1.2300,
                    "negativeZero": -0.00,
                    "huge": 1e10000
                }""");
        assertEquals(JsonUtil.toJsonPrettyStr("-0"), "-0");
    }

    @Test
    public void sortedPrettyPrintShouldPreserveNumbersAndArrayOrder() {
        String formatted = JsonUtil.toJsonPrettyStrWithSortedKeys("""
                {"z":277669379.24,"a":[{"z":null,"n":-0.00,"a":0.0000001234},1.2300,1e10000]}""");

        assertEquals(formatted, """
                {
                    "a": [
                        {
                            "a": 0.0000001234,
                            "n": -0.00,
                            "z": null
                        },
                        1.2300,
                        1e10000
                    ],
                    "z": 277669379.24
                }""");
    }

    @Test
    public void prettyPrintersShouldRejectMalformedJsonAndTrailingValues() {
        for (String invalid : new String[]{"{\"a\":[1,}", "{} []"}) {
            assertThrows(JacksonException.class, () -> JsonUtil.toJsonPrettyStr(invalid));
            assertThrows(JacksonException.class, () -> JsonUtil.toJsonPrettyStrWithSortedKeys(invalid));
        }
        assertThrows(JacksonException.class, () -> JsonUtil.toJsonPrettyStr("{\"a\":1 // comment\n} []"));
    }

    @Test
    public void cleanJsonCommentsShouldPreserveNumbersAndDuplicateFields() {
        assertEquals(JsonUtil.cleanJsonComments(
                        "{ // c\n \"n\": 0.10000000000000000001, \"e\": 1.50E+3, \"i\": -0,\n \"d\": 1, /* c */ \"d\": 2}"),
                "{\"n\":0.10000000000000000001,\"e\":1.50E+3,\"i\":-0,\"d\":1,\"d\":2}");
        assertEquals(JsonUtil.cleanJsonComments("/* c */ 1"), "1");
        assertEquals(JsonUtil.cleanJsonComments("// comment only"), "");
        assertEquals(JsonUtil.cleanJsonComments(""), "");
        assertThrows(JacksonException.class, () -> JsonUtil.cleanJsonComments("{} []"));
        assertThrows(JacksonException.class, () -> JsonUtil.cleanJsonComments("{\"a\": // c\n"));
    }

    @Test
    public void jsonValidationShouldAcceptCommentsAndRejectMalformedValues() {
        JsonUtil.validateJson("");
        JsonUtil.validateJson("// comment only");
        JsonUtil.validateJson("/* comment */ false");
        JsonUtil.validateJson("{\"a\": [1, /* comment */ 2]}");

        for (String invalid : new String[]{"{\"a\":1 \"b\":2}", "[1 2]", "{\"a\":", "\"\\q\"", "{} []"}) {
            assertThrows(JacksonException.class, () -> JsonUtil.validateJson(invalid));
        }
    }

    @Test(description = "JSON 结构比较应忽略对象字段顺序，但保留数组顺序")
    public void structurallyEqualShouldCompareParsedJson() {
        assertTrue(JsonUtil.isStructurallyEqual("{\"a\":1,\"b\":[2,3]}", "{\"b\":[2,3],\"a\":1}"));
        assertFalse(JsonUtil.isStructurallyEqual("[1,2]", "[2,1]"));
        assertFalse(JsonUtil.isStructurallyEqual("plain text", "plain text"));
    }
}
