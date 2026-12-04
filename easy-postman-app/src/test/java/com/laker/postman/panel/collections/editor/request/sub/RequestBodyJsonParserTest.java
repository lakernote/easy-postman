package com.laker.postman.panel.collections.editor.request.sub;

import com.laker.postman.test.AbstractSwingUiTest;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.parser.ParserNotice;
import org.testng.annotations.Test;

import javax.swing.*;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;

public class RequestBodyJsonParserTest extends AbstractSwingUiTest {

    @Test
    public void bodiesAboveLimitShouldWarnWithoutValidating() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RSyntaxTextArea editor = new RSyntaxTextArea();
            RequestBodyJsonParser parser = new RequestBodyJsonParser(editor, 10);
            editor.addParser(parser);
            editor.setText("{\"value\": 1234567890");
            parser.setActive(true);

            assertEquals(editor.getParserNotices().size(), 1);
            ParserNotice notice = editor.getParserNotices().get(0);
            assertEquals(notice.getLevel(), ParserNotice.Level.WARNING);
            assertFalse(notice.getShowInEditor());
            assertEquals(notice.getMessage(), I18nUtil.getMessage(MessageKeys.REQUEST_BODY_JSON_VALIDATION_LIMIT));

            // The unlocated warning is kept while typing instead of flickering on every edit.
            editor.append(" ");
            assertEquals(editor.getParserNotices().size(), 1);
        });
    }
}
