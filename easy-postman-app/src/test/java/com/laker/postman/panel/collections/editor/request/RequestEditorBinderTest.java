package com.laker.postman.panel.collections.editor.request;

import com.laker.postman.http.request.HttpRequestFactory;
import com.laker.postman.request.model.HttpHeader;
import com.laker.postman.request.model.HttpRequestItem;
import com.laker.postman.request.model.RequestBodyTypes;
import com.laker.postman.request.model.RequestItemProtocolEnum;
import com.laker.postman.request.model.SavedResponse;
import com.laker.postman.test.AbstractSwingUiTest;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.testng.annotations.Test;

import javax.swing.*;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class RequestEditorBinderTest extends AbstractSwingUiTest {

    @Test
    public void populateRawBodyShouldNotLeakIntoBinaryFilePath() throws Exception {
        RequestViewComponents[] viewHolder = new RequestViewComponents[1];
        String[] rawBody = new String[1];
        String[] binaryFilePath = new String[1];

        SwingUtilities.invokeAndWait(() -> {
            viewHolder[0] = RequestViewFactory.create(RequestItemProtocolEnum.HTTP, RequestEditSubPanelType.NORMAL, e -> {
            });
            HttpRequestItem item = new HttpRequestItem();
            item.setMethod("POST");
            item.setUrl("https://example.com");
            item.setBodyType(RequestBodyTypes.BODY_TYPE_RAW);
            item.setBody("{\"hello\":\"world\"}");

            new RequestEditorBinder(viewHolder[0]).populate(item);
            rawBody[0] = viewHolder[0].requestBodyPanel.getRawBody();
            binaryFilePath[0] = viewHolder[0].requestBodyPanel.getBinaryFilePath();
        });

        assertEquals(rawBody[0], "{\"hello\":\"world\"}");
        assertEquals(binaryFilePath[0], "");
    }

    @Test
    public void populateShouldValidateIncompleteBodyDeclaredAsJson() throws Exception {
        CountDownLatch validated = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            RequestViewComponents view = RequestViewFactory.create(
                    RequestItemProtocolEnum.HTTP, RequestEditSubPanelType.NORMAL, e -> {});
            HttpRequestItem item = new HttpRequestItem();
            item.setMethod("POST");
            item.setUrl("https://example.com");
            item.setBodyType(RequestBodyTypes.BODY_TYPE_RAW);
            item.setBody("{\"hello\":");
            item.setHeadersList(List.of(new HttpHeader(true, "content-type", "Application/Problem+JSON; charset=utf-8")));
            RSyntaxTextArea editor = view.requestBodyPanel.getBodyArea();
            editor.addPropertyChangeListener(RSyntaxTextArea.PARSER_NOTICES_PROPERTY, event -> {
                if (!editor.getParserNotices().isEmpty()) {
                    validated.countDown();
                }
            });

            new RequestEditorBinder(view).populate(item);

            assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_JSON);
        });
        assertTrue(validated.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void blankRequestShouldUseJsonWhenSwitchingToRaw() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RequestViewComponents view = RequestViewFactory.create(
                    RequestItemProtocolEnum.HTTP, RequestEditSubPanelType.NORMAL, e -> {});
            new RequestEditorBinder(view).populate(HttpRequestFactory.createBlankRequest(RequestItemProtocolEnum.HTTP));
            RequestEditorUiBinder.bindBodyTypeHeaderSync(view.requestBodyPanel, view.headersPanel, () -> false);

            view.requestBodyPanel.getBodyTypeComboBox().setSelectedItem(RequestBodyTypes.BODY_TYPE_RAW);

            assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_JSON);
            assertTrue(view.headersPanel.getHeadersListFromModel().stream()
                    .anyMatch(header -> "Content-Type".equalsIgnoreCase(header.getKey())
                            && "application/json".equals(header.getValue())));
        });
    }

    @Test
    public void populateShouldHandleLegacyAutomaticJsonHeader() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RequestViewComponents view = RequestViewFactory.create(
                    RequestItemProtocolEnum.HTTP, RequestEditSubPanelType.NORMAL, e -> {});
            RequestEditorBinder binder = new RequestEditorBinder(view);
            HttpRequestItem item = HttpRequestFactory.createBlankRequest(RequestItemProtocolEnum.HTTP);
            item.setBodyType(RequestBodyTypes.BODY_TYPE_RAW);
            item.setHeadersList(List.of(new HttpHeader(true, "Content-Type", "application/json")));

            item.setBody("<root/>");
            binder.populate(item);
            assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_XML);
            assertTrue(view.requestBodyPanel.getBodyArea().getParserNotices().isEmpty());

            for (String plainText : List.of("[INFO] Ready", "< 10")) {
                item.setBody(plainText);
                binder.populate(item);
                assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_TEXT);
                assertTrue(view.requestBodyPanel.getBodyArea().getParserNotices().isEmpty());
            }

            item.setBody("42");
            binder.populate(item);
            assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_JSON);
            assertTrue(view.requestBodyPanel.getBodyArea().getParserNotices().isEmpty());

            for (String malformedJson : List.of("{a:1}", "tru")) {
                item.setBody(malformedJson);
                binder.populate(item);
                assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_JSON);
            }

            item.setHeadersList(List.of(new HttpHeader(true, "Content-Type", "application/x-ndjson")));
            item.setBody("{\"a\":1}\n{\"a\":2}");
            binder.populate(item);
            assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_TEXT);
            assertTrue(view.requestBodyPanel.getBodyArea().getParserNotices().isEmpty());

            item.setHeadersList(List.of(new HttpHeader(true, "Content-Type", "text/plain")));
            item.setBody("{This is literal text}");
            binder.populate(item);
            assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_TEXT);
            assertTrue(view.requestBodyPanel.getBodyArea().getParserNotices().isEmpty());
        });
    }

    @Test
    public void savedTruncatedBodyShouldSkipJsonValidationUntilNormalBodyIsLoaded() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RequestViewComponents view = RequestViewFactory.create(
                    RequestItemProtocolEnum.HTTP, RequestEditSubPanelType.NORMAL, e -> {});
            RequestEditorBinder binder = new RequestEditorBinder(view);
            SavedResponse.OriginalRequest original = new SavedResponse.OriginalRequest();
            original.setMethod("POST");
            original.setUrl("https://example.com");
            original.setBodyType(RequestBodyTypes.BODY_TYPE_RAW);
            original.setBody("{\"payload\":\"truncated");
            original.setBodyTruncated(true);

            binder.populateSavedResponseRequest(original);
            RSyntaxTextArea editor = view.requestBodyPanel.getBodyArea();
            var jsonParser = IntStream.range(0, editor.getParserCount())
                    .mapToObj(editor::getParser)
                    .filter(parser -> parser.getClass().getSimpleName().equals("RequestBodyJsonParser"))
                    .findFirst().orElseThrow();
            assertEquals(view.requestBodyPanel.getRawTypeComboBox().getSelectedItem(), RequestBodyTypes.RAW_TYPE_JSON);
            assertFalse(jsonParser.isEnabled());

            HttpRequestItem item = HttpRequestFactory.createBlankRequest(RequestItemProtocolEnum.HTTP);
            item.setBodyType(RequestBodyTypes.BODY_TYPE_RAW);
            item.setBody("{\"payload\":\"complete\"}");
            binder.populate(item);
            assertTrue(jsonParser.isEnabled());
        });
    }

    @Test
    public void populateBinaryBodyShouldNotLeakFilePathIntoRawBody() throws Exception {
        RequestViewComponents[] viewHolder = new RequestViewComponents[1];
        String[] rawBody = new String[1];
        String[] binaryFilePath = new String[1];

        SwingUtilities.invokeAndWait(() -> {
            viewHolder[0] = RequestViewFactory.create(RequestItemProtocolEnum.HTTP, RequestEditSubPanelType.NORMAL, e -> {
            });
            HttpRequestItem item = new HttpRequestItem();
            item.setMethod("POST");
            item.setUrl("https://example.com");
            item.setBodyType(RequestBodyTypes.BODY_TYPE_BINARY);
            item.setBody("/tmp/upload.bin");

            new RequestEditorBinder(viewHolder[0]).populate(item);
            rawBody[0] = viewHolder[0].requestBodyPanel.getRawBody();
            binaryFilePath[0] = viewHolder[0].requestBodyPanel.getBinaryFilePath();
        });

        assertEquals(rawBody[0], "");
        assertEquals(binaryFilePath[0], "/tmp/upload.bin");
    }

    @Test
    public void collectCurrentDraftShouldIgnoreHiddenRawTextForNoneBodyType() throws Exception {
        RequestViewComponents[] viewHolder = new RequestViewComponents[1];
        String[] collectedBody = new String[1];

        SwingUtilities.invokeAndWait(() -> {
            viewHolder[0] = RequestViewFactory.create(RequestItemProtocolEnum.HTTP, RequestEditSubPanelType.NORMAL, e -> {
            });
            viewHolder[0].requestBodyPanel.setRawBodyText("{\"stale\":true}");
            viewHolder[0].requestBodyPanel.getBodyTypeComboBox().setSelectedItem(RequestBodyTypes.BODY_TYPE_NONE);

            collectedBody[0] = new RequestEditorBinder(viewHolder[0])
                    .collectCurrentDraft("id", "name", RequestItemProtocolEnum.HTTP, null, true)
                    .getBody();
        });

        assertEquals(collectedBody[0], "");
    }
}
