package com.laker.postman.test;

import lombok.experimental.UtilityClass;

import javax.swing.*;
import java.util.HashMap;
import java.util.Map;

@UtilityClass
public class ThemeTokenTestSupport {
    public static Map<String, Object> remember(String... keys) {
        Map<String, Object> overrides = new HashMap<>();
        for (String key : keys) {
            // UIManager.get also reads look-and-feel defaults. Capture only the developer entry.
            Object override = UIManager.put(key, null);
            if (override != null) {
                UIManager.put(key, override);
            }
            overrides.put(key, override);
        }
        return overrides;
    }

    public static void restore(Map<String, Object> overrides) {
        for (Map.Entry<String, Object> entry : overrides.entrySet()) {
            UIManager.put(entry.getKey(), entry.getValue());
        }
    }
}
