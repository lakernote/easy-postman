package com.laker.postman.panel.collections.tree.coordinator;

import com.laker.postman.collection.model.RequestGroup;
import com.laker.postman.common.UiSingletonFactory;
import com.laker.postman.common.UiSingletonPanel;
import com.laker.postman.common.component.MarkdownEditorPanel;
import com.laker.postman.panel.collections.editor.RequestEditorPanel;
import com.laker.postman.panel.collections.editor.request.RequestEditSubPanel;
import com.laker.postman.panel.collections.editor.request.sub.AuthTabPanel;
import com.laker.postman.panel.collections.editor.request.sub.EasyRequestHttpHeadersPanel;
import com.laker.postman.panel.collections.editor.request.sub.EasyRequestParamsPanel;
import com.laker.postman.panel.collections.editor.request.sub.RequestBodyPanel;
import com.laker.postman.panel.collections.editor.request.sub.RequestSettingsPanel;
import com.laker.postman.panel.collections.editor.request.sub.ScriptPanel;
import com.laker.postman.panel.collections.tree.CollectionTreePanel;
import com.laker.postman.panel.collections.tree.adapter.SwingCollectionTreePersistence;
import com.laker.postman.panel.collections.tree.adapter.SwingSavedResponseTreeMutation;
import com.laker.postman.request.edit.HttpRequestSettingsDraft;
import com.laker.postman.request.model.HttpHeader;
import com.laker.postman.request.model.HttpParam;
import com.laker.postman.request.model.HttpRequestItem;
import com.laker.postman.request.model.HttpRequestProxyPolicy;
import com.laker.postman.request.model.HttpRequestVersions;
import com.laker.postman.request.model.RequestAuthTypes;
import com.laker.postman.request.model.RequestBodyTypes;
import com.laker.postman.request.model.RequestItemProtocolEnum;
import com.laker.postman.request.model.SavedResponse;
import com.laker.postman.service.collections.CollectionTreeNodes;
import com.laker.postman.test.AbstractSwingUiTest;
import org.testng.annotations.Test;

import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * Regression coverage for duplicating a request whose editor holds unsaved changes.
 * The tree node keeps the last saved request; duplicate/copy actions must use the open editor state.
 */
public class RequestTreeDuplicateCurrentStateTest extends AbstractSwingUiTest {

    private static final String REQUEST_ID = "duplicate-current-state-request";
    private static final String EXAMPLE_ID = "duplicate-current-state-example";
    private static final String SAVED_URL = "https://example.com/saved";
    private static final String CURRENT_URL = "https://example.com/current";
    private static final String CURRENT_METHOD = "POST";

    @Test
    public void duplicateShouldCopyCurrentEditorState() throws Exception {
        AtomicReference<HttpRequestItem> duplicateRef = new AtomicReference<>();
        AtomicReference<DefaultMutableTreeNode> duplicateNodeRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Path file = null;
            JFrame frame = null;
            RequestEditorPanel editor = null;
            try {
                file = Files.createTempFile("duplicate-current-state-", ".json");

                SavedResponse example = new SavedResponse();
                example.setId(EXAMPLE_ID);
                example.setName("Saved Example");

                HttpRequestItem saved = new HttpRequestItem();
                saved.setId(REQUEST_ID);
                saved.setName("Saved Request");
                saved.setMethod("GET");
                saved.setUrl(SAVED_URL);
                saved.setProtocol(RequestItemProtocolEnum.HTTP);
                saved.setResponse(new ArrayList<>(List.of(example)));

                DefaultMutableTreeNode root = new DefaultMutableTreeNode(CollectionTreePanel.ROOT);
                DefaultMutableTreeNode groupNode = CollectionTreeNodes.groupNode(new RequestGroup("Group"));
                DefaultMutableTreeNode requestNode = CollectionTreeNodes.requestNodeWithExamples(saved);
                groupNode.add(requestNode);
                root.add(groupNode);
                DefaultTreeModel model = new DefaultTreeModel(root);

                editor = UiSingletonFactory.getInstance(RequestEditorPanel.class);
                editor.getTabbedPane().removeAll();
                RequestEditSubPanel tab = new RequestEditSubPanel(REQUEST_ID, saved.getProtocol());
                tab.initPanelData(saved);
                tab.getRequestLinePanel().getUrlField().setText(CURRENT_URL);
                tab.getRequestLinePanel().getMethodBox().setSelectedItem(CURRENT_METHOD);
                editor.getTabbedPane().addTab("Saved Request", tab);
                editor.getTabbedPane().setSelectedIndex(0);

                JTree tree = new JTree(model);
                tree.setRootVisible(false);
                frame = new JFrame("Duplicate current state test");
                frame.setSize(320, 200);
                frame.add(new JScrollPane(tree));
                frame.setVisible(true);

                FixturePanel panel;
                UiSingletonPanel.setFactoryCreationAllowed(true);
                try {
                    panel = new FixturePanel(tree, model, root,
                            new SwingCollectionTreePersistence(file.toString(), root, model));
                } finally {
                    UiSingletonPanel.setFactoryCreationAllowed(false);
                }
                RequestTreeCoordinator coordinator = new RequestTreeCoordinator(tree, panel);

                SwingSavedResponseTreeMutation.removeSavedResponse(root, REQUEST_ID, EXAMPLE_ID).orElseThrow();
                assertEquals(requestNode.getChildCount(), 0, "deleting the only Example should remove its tree node");

                tree.setSelectionPath(new TreePath(requestNode.getPath()));

                coordinator.duplicateSelectedRequests();

                assertEquals(groupNode.getChildCount(), 2, "duplicate should insert exactly one sibling");
                DefaultMutableTreeNode copyNode = (DefaultMutableTreeNode) groupNode.getChildAt(1);
                duplicateNodeRef.set(copyNode);
                duplicateRef.set(CollectionTreeNodes.request(copyNode).orElse(null));
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            } finally {
                if (editor != null) {
                    editor.getTabbedPane().removeAll();
                }
                if (frame != null) {
                    frame.dispose();
                }
                if (file != null) {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException ignored) {
                        // Best-effort cleanup of the temporary collection file.
                    }
                }
            }
        });

        HttpRequestItem duplicate = duplicateRef.get();
        assertNotNull(duplicate, "duplicate action should create a new request node");
        assertEquals(duplicate.getUrl(), CURRENT_URL,
                "duplicate must copy the editor's current URL, not the saved tree item");
        assertEquals(duplicate.getMethod(), CURRENT_METHOD,
                "duplicate must copy the editor's current method, not the saved tree item");
        assertNotEquals(duplicate.getId(), REQUEST_ID, "duplicate must get a new request id");
        assertTrue(duplicate.getName().startsWith("Saved Request"),
                "duplicate should keep the current request name with a copy suffix");
        assertNotNull(duplicate.getResponse(), "duplicate should carry an Examples list");
        assertTrue(duplicate.getResponse().isEmpty(),
                "duplicate must use the collection tree's current Examples even when the list is empty");
        assertEquals(duplicateNodeRef.get().getChildCount(), 0,
                "duplicate tree node must not show Examples deleted from the collection tree");
    }

    @Test
    public void duplicateGroupShouldCopyCurrentEditorFieldsOfRequestsUnderIt() throws Exception {
        String currentUrl = "https://example.com/updated?page=7";
        String currentBody = "{\"message\":\"updated\"}";
        String currentDocs = "# Updated documentation\n\nDetails from editor.";
        String currentPrescript = "pm.test('prescript', () => {});";
        String currentPostscript = "console.log('postscript');";
        String currentToken = "editor-bearer-token";

        AtomicReference<HttpRequestItem> copiedRequestRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Path file = null;
            JFrame frame = null;
            RequestEditorPanel editor = null;
            try {
                file = Files.createTempFile("duplicate-group-current-state-", ".json");

                HttpRequestItem saved = new HttpRequestItem();
                saved.setId("tree-copy-request");
                saved.setName("Child Request");
                saved.setMethod("GET");
                saved.setUrl("https://example.com/saved");
                saved.setProtocol(RequestItemProtocolEnum.HTTP);

                DefaultMutableTreeNode root = new DefaultMutableTreeNode(CollectionTreePanel.ROOT);
                DefaultMutableTreeNode groupNode = CollectionTreeNodes.groupNode(new RequestGroup("Group"));
                DefaultMutableTreeNode requestNode = CollectionTreeNodes.requestNode(saved);
                groupNode.add(requestNode);
                root.add(groupNode);
                DefaultTreeModel model = new DefaultTreeModel(root);

                editor = UiSingletonFactory.getInstance(RequestEditorPanel.class);
                editor.getTabbedPane().removeAll();
                RequestEditSubPanel tab = new RequestEditSubPanel(saved.getId(), saved.getProtocol());
                tab.initPanelData(saved);

                tab.getRequestLinePanel().getMethodBox().setSelectedItem("POST");

                RequestBodyPanel bodyPanel = editorViewComponent(tab, "requestBodyPanel", RequestBodyPanel.class);
                bodyPanel.getBodyTypeComboBox().setSelectedItem(RequestBodyPanel.BODY_TYPE_RAW);
                bodyPanel.getRawTypeComboBox().setSelectedItem(RequestBodyPanel.RAW_TYPE_JSON);
                bodyPanel.setRawBodyText(currentBody);

                tab.getRequestLinePanel().getUrlField().setText(currentUrl);

                EasyRequestParamsPanel paramsPanel = editorViewComponent(tab, "paramsPanel", EasyRequestParamsPanel.class);
                paramsPanel.setParamsList(List.of(new HttpParam(true, "page", "7", "Page number")));

                EasyRequestHttpHeadersPanel headersPanel =
                        editorViewComponent(tab, "headersPanel", EasyRequestHttpHeadersPanel.class);
                headersPanel.setHeadersList(List.of(
                        new HttpHeader(true, "X-Editor-Header", "editor-header-value", "Editor header description")
                ));

                MarkdownEditorPanel descriptionEditor =
                        editorViewComponent(tab, "descriptionEditor", MarkdownEditorPanel.class);
                descriptionEditor.setText(currentDocs);

                ScriptPanel scriptPanel = editorViewComponent(tab, "scriptPanel", ScriptPanel.class);
                scriptPanel.setPrescript(currentPrescript);
                scriptPanel.setPostscript(currentPostscript);

                AuthTabPanel authPanel = editorViewComponent(tab, "authTabPanel", AuthTabPanel.class);
                authPanel.setAuthType(RequestAuthTypes.AUTH_TYPE_BEARER);
                authPanel.setToken(currentToken);

                RequestSettingsPanel settingsPanel =
                        editorViewComponent(tab, "requestSettingsPanel", RequestSettingsPanel.class);
                settingsPanel.populate(HttpRequestSettingsDraft.builder()
                        .followRedirects(true)
                        .cookieJarEnabled(false)
                        .proxyPolicy(HttpRequestProxyPolicy.NO_PROXY)
                        .httpVersion(HttpRequestVersions.HTTP_2)
                        .requestTimeoutMs(12345)
                        .build());

                editor.getTabbedPane().addTab(saved.getName(), tab);
                editor.getTabbedPane().setSelectedIndex(0);

                JTree tree = new JTree(model);
                tree.setRootVisible(false);
                frame = new JFrame("Duplicate group current state test");
                frame.setSize(320, 200);
                frame.add(new JScrollPane(tree));
                frame.setVisible(true);

                FixturePanel panel;
                UiSingletonPanel.setFactoryCreationAllowed(true);
                try {
                    panel = new FixturePanel(tree, model, root,
                            new SwingCollectionTreePersistence(file.toString(), root, model));
                } finally {
                    UiSingletonPanel.setFactoryCreationAllowed(false);
                }
                RequestTreeCoordinator coordinator = new RequestTreeCoordinator(tree, panel);
                tree.setSelectionPath(new TreePath(groupNode.getPath()));

                coordinator.duplicateSelectedGroup();

                assertEquals(root.getChildCount(), 2, "duplicating the group should insert one sibling group");
                DefaultMutableTreeNode copiedGroupNode = (DefaultMutableTreeNode) root.getChildAt(1);
                assertEquals(copiedGroupNode.getChildCount(), 1, "copied group should contain the child request");
                DefaultMutableTreeNode copiedRequestNode = (DefaultMutableTreeNode) copiedGroupNode.getChildAt(0);
                copiedRequestRef.set(CollectionTreeNodes.request(copiedRequestNode).orElse(null));
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            } finally {
                if (editor != null) {
                    editor.getTabbedPane().removeAll();
                }
                if (frame != null) {
                    frame.dispose();
                }
                if (file != null) {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException ignored) {
                        // Best-effort cleanup of the temporary collection file.
                    }
                }
            }
        });

        HttpRequestItem copied = copiedRequestRef.get();
        assertNotNull(copied, "copied group should contain a request node");
        assertNotEquals(copied.getId(), "tree-copy-request", "copied request must get a new id");
        assertEquals(copied.getMethod(), "POST", "copied request should keep the editor method");
        assertEquals(copied.getUrl(), currentUrl, "copied request should keep the editor URL");
        assertTrue(copied.getHeadersList().stream().anyMatch(header ->
                        "X-Editor-Header".equalsIgnoreCase(header.getKey())
                                && "editor-header-value".equals(header.getValue())
                                && "Editor header description".equals(header.getDescription())),
                "copied request should keep the editor headers");
        assertEquals(copied.getBodyType(), RequestBodyTypes.BODY_TYPE_RAW,
                "copied request should keep the editor body type");
        assertEquals(copied.getBody(), currentBody, "copied request should keep the editor body");
        assertTrue(copied.getParamsList().stream().anyMatch(param ->
                        "page".equals(param.getKey())
                                && "7".equals(param.getValue())
                                && "Page number".equals(param.getDescription())),
                "copied request should keep the editor query params");
        assertEquals(copied.getDescription(), currentDocs, "copied request should keep the editor docs");
        assertEquals(copied.getPrescript(), currentPrescript, "copied request should keep the prescript");
        assertEquals(copied.getPostscript(), currentPostscript, "copied request should keep the postscript");
        assertEquals(copied.getAuthType(), RequestAuthTypes.AUTH_TYPE_BEARER,
                "copied request should keep the editor auth type");
        assertEquals(copied.getAuthToken(), currentToken, "copied request should keep the editor auth token");
        assertEquals(copied.getFollowRedirects(), Boolean.TRUE, "copied request should keep follow-redirects setting");
        assertEquals(copied.getCookieJarEnabled(), Boolean.FALSE, "copied request should keep cookie-jar setting");
        assertEquals(copied.getProxyPolicy(), HttpRequestProxyPolicy.NO_PROXY,
                "copied request should keep proxy policy setting");
        assertEquals(copied.getHttpVersion(), HttpRequestVersions.HTTP_2,
                "copied request should keep HTTP version setting");
        assertEquals(copied.getRequestTimeoutMs(), Integer.valueOf(12345),
                "copied request should keep request timeout setting");
    }

    @Test
    public void duplicateGroupShouldCopyCurrentEditorFieldsAcrossNestedGroups() throws Exception {
        String level1RequestId = "nested-level-1-request";
        String level2RequestId = "nested-level-2-request";
        String level3RequestId = "nested-level-3-request";
        ExpectedEditorState level1State = new ExpectedEditorState(
                "POST",
                "https://example.com/level-1/current?scope=level-1",
                new HttpHeader(true, "X-Level-Header", "level-1-value", "Level 1 header"),
                "{\"level\":1}",
                new HttpParam(true, "scope", "level-1", "Level 1 scope"),
                "# Level 1 docs",
                "pm.test('level-1-pre', () => {});",
                "console.log('level-1-post');",
                "token-level-1",
                1101);
        ExpectedEditorState level2State = new ExpectedEditorState(
                "PUT",
                "https://example.com/level-2/current?scope=level-2",
                new HttpHeader(true, "X-Level-Header", "level-2-value", "Level 2 header"),
                "{\"level\":2}",
                new HttpParam(true, "scope", "level-2", "Level 2 scope"),
                "# Level 2 docs",
                "pm.test('level-2-pre', () => {});",
                "console.log('level-2-post');",
                "token-level-2",
                2202);
        ExpectedEditorState level3State = new ExpectedEditorState(
                "PATCH",
                "https://example.com/level-3/current?scope=level-3",
                new HttpHeader(true, "X-Level-Header", "level-3-value", "Level 3 header"),
                "{\"level\":3}",
                new HttpParam(true, "scope", "level-3", "Level 3 scope"),
                "# Level 3 docs",
                "pm.test('level-3-pre', () => {});",
                "console.log('level-3-post');",
                "token-level-3",
                3303);

        AtomicReference<HttpRequestItem> copiedLevel1Ref = new AtomicReference<>();
        AtomicReference<HttpRequestItem> copiedLevel2Ref = new AtomicReference<>();
        AtomicReference<HttpRequestItem> copiedLevel3Ref = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Path file = null;
            JFrame frame = null;
            RequestEditorPanel editor = null;
            try {
                file = Files.createTempFile("duplicate-nested-group-current-state-", ".json");

                HttpRequestItem savedLevel1 = requestItem(
                        level1RequestId, "Level 1 Request", "https://example.com/level-1/saved");
                HttpRequestItem savedLevel2 = requestItem(
                        level2RequestId, "Level 2 Request", "https://example.com/level-2/saved");
                HttpRequestItem savedLevel3 = requestItem(
                        level3RequestId, "Level 3 Request", "https://example.com/level-3/saved");

                DefaultMutableTreeNode root = new DefaultMutableTreeNode(CollectionTreePanel.ROOT);
                DefaultMutableTreeNode group1Node = CollectionTreeNodes.groupNode(new RequestGroup("Level 1 Group"));
                DefaultMutableTreeNode group2Node = CollectionTreeNodes.groupNode(new RequestGroup("Level 2 Group"));
                DefaultMutableTreeNode group3Node = CollectionTreeNodes.groupNode(new RequestGroup("Level 3 Group"));
                group1Node.add(CollectionTreeNodes.requestNode(savedLevel1));
                group1Node.add(group2Node);
                group2Node.add(CollectionTreeNodes.requestNode(savedLevel2));
                group2Node.add(group3Node);
                group3Node.add(CollectionTreeNodes.requestNode(savedLevel3));
                root.add(group1Node);
                DefaultTreeModel model = new DefaultTreeModel(root);

                editor = UiSingletonFactory.getInstance(RequestEditorPanel.class);
                editor.getTabbedPane().removeAll();
                openRequestTab(editor, savedLevel1, level1State);
                openRequestTab(editor, savedLevel2, level2State);
                openRequestTab(editor, savedLevel3, level3State);
                editor.getTabbedPane().setSelectedIndex(0);

                JTree tree = new JTree(model);
                tree.setRootVisible(false);
                frame = new JFrame("Duplicate nested group current state test");
                frame.setSize(320, 200);
                frame.add(new JScrollPane(tree));
                frame.setVisible(true);

                FixturePanel panel;
                UiSingletonPanel.setFactoryCreationAllowed(true);
                try {
                    panel = new FixturePanel(tree, model, root,
                            new SwingCollectionTreePersistence(file.toString(), root, model));
                } finally {
                    UiSingletonPanel.setFactoryCreationAllowed(false);
                }
                RequestTreeCoordinator coordinator = new RequestTreeCoordinator(tree, panel);
                tree.setSelectionPath(new TreePath(group1Node.getPath()));

                coordinator.duplicateSelectedGroup();

                assertEquals(root.getChildCount(), 2, "duplicating the top group should insert one sibling group");
                DefaultMutableTreeNode copiedGroup1Node = (DefaultMutableTreeNode) root.getChildAt(1);
                assertEquals(copiedGroup1Node.getChildCount(), 2,
                        "copied level 1 group should contain its request and level 2 group");
                DefaultMutableTreeNode copiedRequest1Node =
                        (DefaultMutableTreeNode) copiedGroup1Node.getChildAt(0);
                DefaultMutableTreeNode copiedGroup2Node =
                        (DefaultMutableTreeNode) copiedGroup1Node.getChildAt(1);
                assertEquals(copiedGroup2Node.getChildCount(), 2,
                        "copied level 2 group should contain its request and level 3 group");
                DefaultMutableTreeNode copiedRequest2Node =
                        (DefaultMutableTreeNode) copiedGroup2Node.getChildAt(0);
                DefaultMutableTreeNode copiedGroup3Node =
                        (DefaultMutableTreeNode) copiedGroup2Node.getChildAt(1);
                assertEquals(copiedGroup3Node.getChildCount(), 1,
                        "copied level 3 group should contain its request");

                DefaultMutableTreeNode copiedRequest3Node =
                        (DefaultMutableTreeNode) copiedGroup3Node.getChildAt(0);
                copiedLevel1Ref.set(CollectionTreeNodes.request(copiedRequest1Node).orElse(null));
                copiedLevel2Ref.set(CollectionTreeNodes.request(copiedRequest2Node).orElse(null));
                copiedLevel3Ref.set(CollectionTreeNodes.request(copiedRequest3Node).orElse(null));
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            } finally {
                if (editor != null) {
                    editor.getTabbedPane().removeAll();
                }
                if (frame != null) {
                    frame.dispose();
                }
                if (file != null) {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException ignored) {
                        // Best-effort cleanup of the temporary collection file.
                    }
                }
            }
        });

        assertCopiedEditorState(copiedLevel1Ref.get(), level1RequestId, level1State, "level 1");
        assertCopiedEditorState(copiedLevel2Ref.get(), level2RequestId, level2State, "level 2");
        assertCopiedEditorState(copiedLevel3Ref.get(), level3RequestId, level3State, "level 3");
    }

    private static HttpRequestItem requestItem(String id, String name, String url) {
        HttpRequestItem item = new HttpRequestItem();
        item.setId(id);
        item.setName(name);
        item.setMethod("GET");
        item.setUrl(url);
        item.setProtocol(RequestItemProtocolEnum.HTTP);
        return item;
    }

    private static void openRequestTab(RequestEditorPanel editor,
                                       HttpRequestItem saved,
                                       ExpectedEditorState state) {
        RequestEditSubPanel tab = new RequestEditSubPanel(saved.getId(), saved.getProtocol());
        tab.initPanelData(saved);
        tab.getRequestLinePanel().getMethodBox().setSelectedItem(state.method());

        RequestBodyPanel bodyPanel = editorViewComponent(tab, "requestBodyPanel", RequestBodyPanel.class);
        bodyPanel.getBodyTypeComboBox().setSelectedItem(RequestBodyPanel.BODY_TYPE_RAW);
        bodyPanel.getRawTypeComboBox().setSelectedItem(RequestBodyPanel.RAW_TYPE_JSON);
        bodyPanel.setRawBodyText(state.body());

        tab.getRequestLinePanel().getUrlField().setText(state.url());

        EasyRequestParamsPanel paramsPanel = editorViewComponent(tab, "paramsPanel", EasyRequestParamsPanel.class);
        paramsPanel.setParamsList(List.of(state.param()));

        EasyRequestHttpHeadersPanel headersPanel =
                editorViewComponent(tab, "headersPanel", EasyRequestHttpHeadersPanel.class);
        headersPanel.setHeadersList(List.of(state.header()));

        MarkdownEditorPanel descriptionEditor =
                editorViewComponent(tab, "descriptionEditor", MarkdownEditorPanel.class);
        descriptionEditor.setText(state.docs());

        ScriptPanel scriptPanel = editorViewComponent(tab, "scriptPanel", ScriptPanel.class);
        scriptPanel.setPrescript(state.prescript());
        scriptPanel.setPostscript(state.postscript());

        AuthTabPanel authPanel = editorViewComponent(tab, "authTabPanel", AuthTabPanel.class);
        authPanel.setAuthType(RequestAuthTypes.AUTH_TYPE_BEARER);
        authPanel.setToken(state.token());

        RequestSettingsPanel settingsPanel =
                editorViewComponent(tab, "requestSettingsPanel", RequestSettingsPanel.class);
        settingsPanel.populate(HttpRequestSettingsDraft.builder()
                .followRedirects(true)
                .cookieJarEnabled(false)
                .proxyPolicy(HttpRequestProxyPolicy.NO_PROXY)
                .httpVersion(HttpRequestVersions.HTTP_2)
                .requestTimeoutMs(state.timeoutMs())
                .build());

        editor.getTabbedPane().addTab(saved.getName(), tab);
    }

    private static void assertCopiedEditorState(HttpRequestItem copied,
                                                String sourceRequestId,
                                                ExpectedEditorState expected,
                                                String levelLabel) {
        assertNotNull(copied, "copied " + levelLabel + " group should contain a request node");
        assertNotEquals(copied.getId(), sourceRequestId,
                "copied " + levelLabel + " request must get a new id");
        assertEquals(copied.getMethod(), expected.method(),
                "copied " + levelLabel + " request should keep the editor method");
        assertEquals(copied.getUrl(), expected.url(),
                "copied " + levelLabel + " request should keep the editor URL");
        assertTrue(copied.getHeadersList().stream().anyMatch(header ->
                        expected.header().getKey().equalsIgnoreCase(header.getKey())
                                && expected.header().getValue().equals(header.getValue())
                                && expected.header().getDescription().equals(header.getDescription())),
                "copied " + levelLabel + " request should keep the editor headers");
        assertEquals(copied.getBodyType(), RequestBodyTypes.BODY_TYPE_RAW,
                "copied " + levelLabel + " request should keep the editor body type");
        assertEquals(copied.getBody(), expected.body(),
                "copied " + levelLabel + " request should keep the editor body");
        assertTrue(copied.getParamsList().stream().anyMatch(param ->
                        expected.param().getKey().equals(param.getKey())
                                && expected.param().getValue().equals(param.getValue())
                                && expected.param().getDescription().equals(param.getDescription())),
                "copied " + levelLabel + " request should keep the editor query params");
        assertEquals(copied.getDescription(), expected.docs(),
                "copied " + levelLabel + " request should keep the editor docs");
        assertEquals(copied.getPrescript(), expected.prescript(),
                "copied " + levelLabel + " request should keep the prescript");
        assertEquals(copied.getPostscript(), expected.postscript(),
                "copied " + levelLabel + " request should keep the postscript");
        assertEquals(copied.getAuthType(), RequestAuthTypes.AUTH_TYPE_BEARER,
                "copied " + levelLabel + " request should keep the editor auth type");
        assertEquals(copied.getAuthToken(), expected.token(),
                "copied " + levelLabel + " request should keep the editor auth token");
        assertEquals(copied.getFollowRedirects(), Boolean.TRUE,
                "copied " + levelLabel + " request should keep follow-redirects setting");
        assertEquals(copied.getCookieJarEnabled(), Boolean.FALSE,
                "copied " + levelLabel + " request should keep cookie-jar setting");
        assertEquals(copied.getProxyPolicy(), HttpRequestProxyPolicy.NO_PROXY,
                "copied " + levelLabel + " request should keep proxy policy setting");
        assertEquals(copied.getHttpVersion(), HttpRequestVersions.HTTP_2,
                "copied " + levelLabel + " request should keep HTTP version setting");
        assertEquals(copied.getRequestTimeoutMs(), Integer.valueOf(expected.timeoutMs()),
                "copied " + levelLabel + " request should keep request timeout setting");
    }

    private record ExpectedEditorState(
            String method,
            String url,
            HttpHeader header,
            String body,
            HttpParam param,
            String docs,
            String prescript,
            String postscript,
            String token,
            int timeoutMs) {
    }

    private static <T> T editorViewComponent(RequestEditSubPanel tab, String fieldName, Class<T> type) {
        try {
            Field viewField = RequestEditSubPanel.class.getDeclaredField("view");
            viewField.setAccessible(true);
            Object view = viewField.get(tab);
            Field componentField = view.getClass().getDeclaredField(fieldName);
            componentField.setAccessible(true);
            return type.cast(componentField.get(view));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to access editor view field: " + fieldName, e);
        }
    }

    private static final class FixturePanel extends CollectionTreePanel {
        private final JTree tree;
        private final DefaultTreeModel model;
        private final DefaultMutableTreeNode root;
        private final SwingCollectionTreePersistence persistence;

        private FixturePanel(JTree tree, DefaultTreeModel model, DefaultMutableTreeNode root,
                             SwingCollectionTreePersistence persistence) {
            this.tree = tree;
            this.model = model;
            this.root = root;
            this.persistence = persistence;
        }

        @Override
        protected void initUI() {
        }

        @Override
        protected void registerListeners() {
        }

        @Override
        public JTree getRequestTree() {
            return tree;
        }

        @Override
        public DefaultTreeModel getTreeModel() {
            return model;
        }

        @Override
        public DefaultMutableTreeNode getRootTreeNode() {
            return root;
        }

        @Override
        public SwingCollectionTreePersistence getCollectionTreePersistence() {
            return persistence;
        }
    }
}
