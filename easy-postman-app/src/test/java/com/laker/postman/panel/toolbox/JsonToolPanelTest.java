package com.laker.postman.panel.toolbox;

import com.laker.postman.common.component.FallbackAwareRSyntaxTextArea;
import com.laker.postman.test.AbstractSwingUiTest;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.testng.annotations.Test;

import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Field;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class JsonToolPanelTest extends AbstractSwingUiTest {

    @Test
    public void shouldUseViewportClippedTokenPainterForJsonEditors() throws Exception {
        JsonToolPanel[] holder = new JsonToolPanel[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = new JsonToolPanel());

        assertViewportClippedTokenPainter(getTextArea(holder[0], "inputArea"));
        assertViewportClippedTokenPainter(getTextArea(holder[0], "outputArea"));
    }

    @Test
    public void shouldSortNestedKeysWithoutRewritingNumbers() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                JsonToolPanel panel = new JsonToolPanel();
                getTextArea(panel, "inputArea").setText("{\"z\":-0.00,\"a\":{\"z\":0.0000001234,\"a\":1.2300}}");
                JButton sortButton = findButton(panel, I18nUtil.getMessage(MessageKeys.TOOLBOX_JSON_SORT_KEYS));
                assertNotNull(sortButton);
                sortButton.doClick();

                assertEquals(getTextArea(panel, "outputArea").getText(), """
                        {
                            "a": {
                                "a": 1.2300,
                                "z": 0.0000001234
                            },
                            "z": -0.00
                        }""");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
    }

    private JButton findButton(Container container, String text) {
        for (Component component : container.getComponents()) {
            if (component instanceof JButton button && text.equals(button.getText())) {
                return button;
            }
            if (component instanceof Container child) {
                JButton button = findButton(child, text);
                if (button != null) {
                    return button;
                }
            }
        }
        return null;
    }

    private void assertViewportClippedTokenPainter(RSyntaxTextArea textArea) throws Exception {
        assertTrue(textArea instanceof FallbackAwareRSyntaxTextArea);
        Field field = RSyntaxTextArea.class.getDeclaredField("tokenPainter");
        field.setAccessible(true);
        Object tokenPainter = field.get(textArea);
        assertEquals(tokenPainter.getClass().getName(),
                "com.laker.postman.common.component.ViewportClippedTokenPainter");
    }

    private RSyntaxTextArea getTextArea(JsonToolPanel panel, String fieldName) throws ReflectiveOperationException {
        Field field = JsonToolPanel.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (RSyntaxTextArea) field.get(panel);
    }
}
