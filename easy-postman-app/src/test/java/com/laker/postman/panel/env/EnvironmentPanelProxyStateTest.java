package com.laker.postman.panel.env;

import com.laker.postman.common.UiSingletonPanel;
import com.laker.postman.common.component.table.EasyVariableTablePanel;
import com.laker.postman.model.Environment;
import com.laker.postman.test.AbstractSwingUiTest;
import org.testng.annotations.Test;

import javax.swing.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.testng.Assert.assertNull;

public class EnvironmentPanelProxyStateTest extends AbstractSwingUiTest {

    @Test
    public void shouldClearProxyEnvironmentWhenNoEnvironmentIsSelected() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            UiSingletonPanel.setFactoryCreationAllowed(true);
            EnvironmentPanel panel;
            try {
                panel = new EnvironmentPanel();
            } finally {
                UiSingletonPanel.setFactoryCreationAllowed(false);
            }

            Environment previous = new Environment("Previous");
            EasyVariableTablePanel variables = new EasyVariableTablePanel();
            EnvironmentProxySettingsPanel proxy = new EnvironmentProxySettingsPanel(null);
            proxy.setEnvironment(previous);
            setField(panel, "variablesTablePanel", variables);
            setField(panel, "proxySettingsPanel", proxy);
            setField(panel, "currentEnvironment", previous);

            invokeLoadVariables(panel, null);

            assertNull(readField(panel, "currentEnvironment"));
            assertNull(readField(proxy, "environment"));
        });
    }

    private static void invokeLoadVariables(EnvironmentPanel panel, Environment environment) {
        try {
            Method method = EnvironmentPanel.class.getDeclaredMethod("loadVariables", Environment.class);
            method.setAccessible(true);
            method.invoke(panel, environment);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Object readField(Object target, String name) {
        try {
            Field field = findField(target.getClass(), name);
            field.setAccessible(true);
            return field.get(target);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static void setField(Object target, String name, Object value) {
        try {
            Field field = findField(target.getClass(), name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
