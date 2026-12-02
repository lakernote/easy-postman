package com.laker.postman.util;

import org.testng.annotations.Test;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.testng.Assert.assertEquals;

public class JsonDisplayUtilTest {

    @Test(description = "JSON 文本展示应保留 JSON5/JSONC 风格注释")
    public void prettyShouldPreserveJsonComments() {
        String formatted = JsonDisplayUtil.pretty("""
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
    public void prettyShouldNotTreatUrlStringAsComment() {
        String formatted = JsonDisplayUtil.pretty("""
                {"url":"https://example.com/a//b"}""");

        assertEquals(formatted, """
                {
                    "url": "https://example.com/a//b"
                }""");
    }

    @Test(description = "JSON 文本展示不应把普通十进制改写为科学计数法")
    public void prettyShouldKeepDecimalValuesInPlainNotation() {
        String formatted = JsonDisplayUtil.pretty("""
                {"amount":277669379.24,"small":0.0000001234,"scale":1.2300}""");

        assertEquals(formatted, """
                {
                    "amount": 277669379.24,
                    "small": 0.0000001234,
                    "scale": 1.2300
                }""");
    }

    @Test(description = "对象输入的小数同样按十进制展示")
    public void prettyShouldKeepDecimalValuesForObjectInput() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("amount", new BigDecimal("277669379.24"));
        payload.put("small", new BigDecimal("1.234E-7"));

        assertEquals(JsonDisplayUtil.pretty(payload), """
                {
                    "amount": 277669379.24,
                    "small": 0.0000001234
                }""");
    }

    @Test(description = "JsonNode 输入与对象输入使用同一套数字规则")
    public void prettyShouldKeepDecimalValuesForJsonNodeInput() {
        JsonNode node = JsonUtil.readTree("{\"amount\":277669379.24}");

        assertEquals(JsonDisplayUtil.pretty(node), """
                {
                    "amount": 277669379.24
                }""");
    }

    @Test(description = "超出常规量级的数字保持原写法，不展开成几百位")
    public void prettyShouldKeepExtremeMagnitudeAsIs() {
        assertEquals(JsonDisplayUtil.pretty("{\"s\":1e400}"), """
                {
                    "s": 1E+400
                }""");
    }
}
