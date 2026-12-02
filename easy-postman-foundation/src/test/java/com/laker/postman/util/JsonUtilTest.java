package com.laker.postman.util;

import org.testng.annotations.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class JsonUtilTest {

    @Test(description = "存储用紧凑输出保持既有记法，不做十进制改写")
    public void compactJsonShouldKeepRawNumberNotation() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("ratio", 1.234e-7);

        assertEquals(JsonUtil.toJson(payload), "{\"ratio\":1.234E-7}");
    }

    @Test(description = "落盘用的对象美化只改排版，不改数字记法")
    public void prettyJsonForStorageShouldNotChangeNumberNotation() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("ratio", 1.234e-7);
        payload.put("tiny", 0.0000001234);

        assertEquals(JsonUtil.toPrettyJson(payload), """
                {
                    "ratio": 1.234E-7,
                    "tiny": 1.234E-7
                }""");
    }

    @Test(description = "遗留入口仍按旧行为输出，语义移交展示工具")
    public void deprecatedPrettyEntryShouldDelegateToDisplay() {
        assertEquals(JsonUtil.toJsonPrettyStr("{\"a\":1}"), """
                {
                    "a": 1
                }""");
        assertEquals(JsonUtil.toPrettyJson(Map.of("a", 1)), JsonUtil.toJsonPrettyStr((Object) Map.of("a", 1)));
    }

    @Test(description = "JSON 结构比较应忽略对象字段顺序，但保留数组顺序")
    public void structurallyEqualShouldCompareParsedJson() {
        assertTrue(JsonUtil.isStructurallyEqual("{\"a\":1,\"b\":[2,3]}", "{\"b\":[2,3],\"a\":1}"));
        assertFalse(JsonUtil.isStructurallyEqual("[1,2]", "[2,1]"));
        assertFalse(JsonUtil.isStructurallyEqual("plain text", "plain text"));
    }
}
