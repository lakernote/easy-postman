package com.laker.postman.test;

import org.testng.annotations.Test;

import javax.swing.UIDefaults;
import javax.swing.UIManager;
import java.util.Map;

import static org.testng.Assert.assertEquals;

public class ThemeTokenTestSupportTest {

    @Test
    public void restoreShouldPreserveOverridesAndLetInheritedValuesFollowThemeDefaults() {
        String inheritedKey = "ThemeTokenTestSupportTest.inherited";
        String overriddenKey = "ThemeTokenTestSupportTest.overridden";
        UIDefaults themeDefaults = UIManager.getLookAndFeelDefaults();

        try {
            themeDefaults.put(inheritedKey, "light");
            themeDefaults.put(overriddenKey, "light");
            UIManager.put(overriddenKey, "light");
            Map<String, Object> savedOverrides = ThemeTokenTestSupport.remember(inheritedKey, overriddenKey);

            UIManager.put(inheritedKey, "temporary");
            UIManager.put(overriddenKey, "temporary");
            ThemeTokenTestSupport.restore(savedOverrides);

            themeDefaults.put(inheritedKey, "dark");
            themeDefaults.put(overriddenKey, "dark");
            assertEquals(UIManager.get(inheritedKey), "dark");
            assertEquals(UIManager.get(overriddenKey), "light");
        } finally {
            UIManager.put(inheritedKey, null);
            UIManager.put(overriddenKey, null);
            themeDefaults.put(inheritedKey, null);
            themeDefaults.put(overriddenKey, null);
        }
    }
}
