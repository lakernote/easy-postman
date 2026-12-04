package com.laker.postman.panel.collections.editor.request.sub;

import com.laker.postman.common.component.FallbackAwareRSyntaxTextArea;
import com.laker.postman.common.component.SearchableTextArea;
import com.laker.postman.common.component.ViewportClippedTokenPainter;
import com.laker.postman.request.model.RequestItemProtocolEnum;
import com.laker.postman.service.setting.ShortcutManager;
import com.laker.postman.test.AbstractSwingUiTest;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.parser.ParserNotice;
import org.testng.annotations.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class RequestBodyPanelTest extends AbstractSwingUiTest {

    @Test
    public void shouldUseViewportClippedTokenPainterForLargeRequestBodies() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        SwingUtilities.invokeAndWait(() -> holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP));

        Field field = RSyntaxTextArea.class.getDeclaredField("tokenPainter");
        field.setAccessible(true);

        assertTrue(holder[0].getBodyArea() instanceof FallbackAwareRSyntaxTextArea);
        assertEquals(field.get(holder[0].getBodyArea()).getClass(), ViewportClippedTokenPainter.class);
    }

    @Test
    public void shouldDisableMatchedBracketPopupForRequestEditor() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];

        SwingUtilities.invokeAndWait(() -> holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP));

        assertFalse(holder[0].getBodyArea().getShowMatchedBracketPopup());
    }

    @Test
    public void rawBodyShouldPreserveUserWhitespace() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].getBodyArea().setText("  {\"a\":1}\n");
        });

        assertEquals(holder[0].getRawBody(), "  {\"a\":1}\n");
    }

    @Test
    public void rawJsonShouldClearImmediatelyAndRevalidateAfterRapidEdits() throws Exception {
        JFrame[] frame = new JFrame[1];
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        CountDownLatch initialValidation = new CountDownLatch(1);
        CountDownLatch validationAfterEdits = new CountDownLatch(1);
        String invalidBody = """
                {
                  // keep comments alongside templates
                  "payload": {{payload}}
                  "url": "{{baseUrl}}"
                }""";
        try {
            SwingUtilities.invokeAndWait(() -> {
                RequestBodyPanel panel = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
                holder[0] = panel;
                frame[0] = new JFrame();
                frame[0].setContentPane(panel);
                frame[0].pack();
                RSyntaxTextArea editor = panel.getBodyArea();
                editor.addPropertyChangeListener(RSyntaxTextArea.PARSER_NOTICES_PROPERTY, event -> {
                    if (!editor.getParserNotices().isEmpty()) {
                        initialValidation.countDown();
                    }
                });
                panel.setRawBodyText(invalidBody);
                panel.getBodyTypeComboBox().setSelectedItem(RequestBodyPanel.BODY_TYPE_RAW);
            });
            assertTrue(initialValidation.await(5, TimeUnit.SECONDS), "Missing comma should be reported");

            SwingUtilities.invokeAndWait(() -> {
                RequestBodyPanel panel = holder[0];
                RSyntaxTextArea editor = panel.getBodyArea();
                Container rawPanel = SwingUtilities.getAncestorOfClass(SearchableTextArea.class, editor).getParent();
                JLabel status = (JLabel) ((BorderLayout) rawPanel.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
                ParserNotice notice = editor.getParserNotices().get(0);
                assertEquals(notice.getOffset(), invalidBody.indexOf("\"url\""));
                assertEquals(status.getText(), I18nUtil.getMessage(MessageKeys.REQUEST_BODY_JSON_MISSING_COMMA,
                        "4", "3"));
                assertEquals(status.getToolTipText(), status.getText());
                assertTrue(status.isVisible());
                assertEquals(panel.getRawBody(), invalidBody);

                editor.addPropertyChangeListener(RSyntaxTextArea.PARSER_NOTICES_PROPERTY, event -> {
                    if (!editor.getParserNotices().isEmpty()) {
                        validationAfterEdits.countDown();
                    }
                });
                int commaPosition = invalidBody.indexOf('\n', invalidBody.indexOf("{{payload}}"));
                editor.insert(",", commaPosition);
                assertTrue(editor.getParserNotices().isEmpty());
                assertTrue(status.isVisible(), "The status line keeps its space while JSON validation is active");
                assertTrue(status.getText() == null || status.getText().isEmpty());

                for (int index = 0; index < 3; index++) {
                    editor.append(" ");
                    assertTrue(editor.getParserNotices().isEmpty());
                }
                editor.replaceRange("", commaPosition, commaPosition + 1);
                assertTrue(editor.getParserNotices().isEmpty());
            });
            assertTrue(validationAfterEdits.await(5, TimeUnit.SECONDS), "The last edit should be validated");
            SwingUtilities.invokeAndWait(() -> {
                RequestBodyPanel panel = holder[0];
                assertFalse(panel.getBodyArea().getParserNotices().isEmpty());
                panel.getRawTypeComboBox().setSelectedItem(RequestBodyPanel.RAW_TYPE_TEXT);
                assertTrue(panel.getBodyArea().getParserNotices().isEmpty());
                Container rawPanel = SwingUtilities.getAncestorOfClass(SearchableTextArea.class, panel.getBodyArea()).getParent();
                assertFalse(((BorderLayout) rawPanel.getLayout()).getLayoutComponent(BorderLayout.SOUTH).isVisible());
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (frame[0] != null) {
                    frame[0].dispose();
                }
            });
        }
    }

    @Test
    public void jsonValidationShouldDiscardResultsAfterRapidFormatSwitch() throws Exception {
        BlockingQueue<ParserNotice> reported = new LinkedBlockingQueue<>();
        String latestBody = "{\n \"first\": 1 \"second\": 2\n}";
        SwingUtilities.invokeAndWait(() -> {
            RequestBodyPanel panel = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            RSyntaxTextArea editor = panel.getBodyArea();
            editor.addPropertyChangeListener(RSyntaxTextArea.PARSER_NOTICES_PROPERTY, event ->
                    reported.addAll(editor.getParserNotices()));
            panel.setRawBodyText("{]");
            panel.getBodyTypeComboBox().setSelectedItem(RequestBodyPanel.BODY_TYPE_RAW);

            // The first result can't be delivered before this EDT event finishes.
            panel.getRawTypeComboBox().setSelectedItem(RequestBodyPanel.RAW_TYPE_TEXT);
            panel.setRawBodyText(latestBody);
            panel.getRawTypeComboBox().setSelectedItem(RequestBodyPanel.RAW_TYPE_JSON);
        });
        ParserNotice notice = reported.poll(5, TimeUnit.SECONDS);
        assertNotNull(notice);
        assertEquals(notice.getOffset(), latestBody.indexOf("\"second\""));
    }

    @Test
    public void httpBodyTypeComboShouldOfferBinary() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];

        SwingUtilities.invokeAndWait(() -> holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP));

        assertTrue(hasBodyType(holder[0], RequestBodyPanel.BODY_TYPE_BINARY));
    }

    @Test
    public void webSocketBodyShouldExposeRawTypeForContentIndicators() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        String[] bodyType = new String[1];
        String[] bodyContent = new String[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.WEBSOCKET);
            holder[0].setRawBodyText("请问答复");
            bodyType[0] = holder[0].getBodyType();
            bodyContent[0] = holder[0].getBodyContent(bodyType[0]);
        });

        assertEquals(bodyType[0], RequestBodyPanel.BODY_TYPE_RAW);
        assertEquals(bodyContent[0], "请问答复");
    }

    @Test
    public void binaryFileSelectionShouldShowFileNameSizeAndTooltip() throws Exception {
        Path file = Files.createTempFile("easy-postman-binary-", ".bin");
        Files.write(file, new byte[]{1, 2, 3, 4});
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        String[] summaryText = new String[1];
        String[] tooltipText = new String[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].setBinaryFilePath(file.toString());
            summaryText[0] = holder[0].getBinaryFileSummaryLabel().getText();
            tooltipText[0] = holder[0].getBinaryFilePathField().getToolTipText();
        });

        assertEquals(holder[0].getBinaryFilePath(), file.toString());
        assertEquals(tooltipText[0], file.toString());
        assertTrue(summaryText[0].contains(file.getFileName().toString()));
        assertTrue(summaryText[0].contains("4 B"));
    }

    @Test
    public void binaryFileSelectionShouldShowDetectedMimeType() throws Exception {
        Path file = Files.createTempFile("easy-postman-binary-", ".png");
        Files.write(file, new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47});
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        String[] summaryText = new String[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].setBinaryFilePath(file.toString());
            summaryText[0] = holder[0].getBinaryFileSummaryLabel().getText();
        });

        assertTrue(summaryText[0].contains("image/png"), "Binary file summary should show detected MIME type: " + summaryText[0]);
    }

    @Test
    public void binaryClearButtonShouldResetPathAndStatus() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        String[] summaryText = new String[1];
        boolean[] clearEnabled = new boolean[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].setBinaryFilePath("/tmp/example.bin");
            holder[0].getBinaryClearButton().doClick();
            summaryText[0] = holder[0].getBinaryFileSummaryLabel().getText();
            clearEnabled[0] = holder[0].getBinaryClearButton().isEnabled();
        });

        assertEquals(holder[0].getBinaryFilePath(), "");
        assertEquals(summaryText[0], I18nUtil.getMessage(MessageKeys.REQUEST_BODY_BINARY_NO_FILE));
        assertFalse(clearEnabled[0]);
    }

    @Test
    public void binaryFilePathFieldShouldNotStretchAcrossWideEditor() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        int[] fieldWidth = new int[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].getBodyTypeComboBox().setSelectedItem(RequestBodyPanel.BODY_TYPE_BINARY);
            holder[0].setSize(2048, 300);
            layoutTree(holder[0]);
            fieldWidth[0] = holder[0].getBinaryFilePathField().getWidth();
        });

        assertTrue(fieldWidth[0] <= 720, "Binary file path field width should stay compact but was " + fieldWidth[0]);
    }

    @Test
    public void binaryFilePathFieldShouldKeepUsableWidthInNarrowEditor() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        int[] fieldWidth = new int[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].getBodyTypeComboBox().setSelectedItem(RequestBodyPanel.BODY_TYPE_BINARY);
            holder[0].setSize(480, 200);
            layoutTree(holder[0]);
            fieldWidth[0] = holder[0].getBinaryFilePathField().getWidth();
        });

        assertTrue(fieldWidth[0] >= 160, "Binary file path field collapsed to " + fieldWidth[0]);
    }

    @Test
    public void binaryFilePathFieldShouldStartNearPickerLeftEdge() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        int[] fieldX = new int[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].getBodyTypeComboBox().setSelectedItem(RequestBodyPanel.BODY_TYPE_BINARY);
            holder[0].setSize(1200, 300);
            layoutTree(holder[0]);
            fieldX[0] = holder[0].getBinaryFilePathField().getX();
        });

        assertTrue(fieldX[0] <= 4, "Binary file path field should not be offset by a redundant label but x was " + fieldX[0]);
    }

    @Test
    public void programmaticRawBodyLoadShouldNotBeUndoable() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].setRawBodyText("{\"loaded\":true}");
            triggerUndo(holder[0]);
        });

        assertEquals(holder[0].getRawBody(), "{\"loaded\":true}");
    }

    @Test
    public void userEditAfterProgrammaticRawBodyLoadShouldRemainUndoable() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].setRawBodyText("{\"loaded\":true}");
            holder[0].getBodyArea().append("\n");
            triggerUndo(holder[0]);
        });

        assertEquals(holder[0].getRawBody(), "{\"loaded\":true}");
    }

    @Test
    public void toggleLineCommentShouldCommentSelectionAndUndoInOneStep() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        String[] commented = new String[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].setRawBodyText("{\n  \"a\": 1\n}");
            holder[0].getBodyArea().selectAll();
            holder[0].toggleLineComment();
            commented[0] = holder[0].getRawBody();
            triggerUndo(holder[0]);
        });

        assertEquals(commented[0], "// {\n//   \"a\": 1\n// }");
        assertEquals(holder[0].getRawBody(), "{\n  \"a\": 1\n}");
    }

    @Test
    public void configuredToggleCommentShortcutShouldToggleCaretLine() throws Exception {
        RequestBodyPanel[] holder = new RequestBodyPanel[1];
        boolean[] consumed = new boolean[1];

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new RequestBodyPanel(RequestItemProtocolEnum.HTTP);
            holder[0].setRawBodyText("a\nb");
            holder[0].getBodyArea().setCaretPosition(0);
            KeyStroke shortcut = ShortcutManager.getKeyStroke(ShortcutManager.TOGGLE_COMMENT);
            java.awt.event.KeyEvent event = new java.awt.event.KeyEvent(holder[0].getBodyArea(),
                    java.awt.event.KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                    shortcut.getModifiers(), shortcut.getKeyCode(), java.awt.event.KeyEvent.CHAR_UNDEFINED);
            for (java.awt.event.KeyListener listener : holder[0].getBodyArea().getKeyListeners()) {
                listener.keyPressed(event);
            }
            consumed[0] = event.isConsumed();
        });

        assertTrue(consumed[0]);
        assertEquals(holder[0].getRawBody(), "// a\nb");
    }

    private static void triggerUndo(RequestBodyPanel panel) {
        Action action = panel.getBodyArea().getActionMap().get("Undo");
        action.actionPerformed(new ActionEvent(panel.getBodyArea(), ActionEvent.ACTION_PERFORMED, "Undo"));
    }

    private static boolean hasBodyType(RequestBodyPanel panel, String bodyType) {
        ComboBoxModel<String> model = panel.getBodyTypeComboBox().getModel();
        for (int i = 0; i < model.getSize(); i++) {
            if (bodyType.equals(model.getElementAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static void layoutTree(Component component) {
        component.doLayout();
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                layoutTree(child);
            }
        }
    }
}
