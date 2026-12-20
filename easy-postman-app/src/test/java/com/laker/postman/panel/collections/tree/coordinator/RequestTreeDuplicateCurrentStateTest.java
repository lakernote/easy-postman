package com.laker.postman.panel.collections.tree.coordinator;

import com.laker.postman.collection.model.RequestGroup;
import com.laker.postman.common.UiSingletonFactory;
import com.laker.postman.common.UiSingletonPanel;
import com.laker.postman.panel.collections.editor.RequestEditorPanel;
import com.laker.postman.panel.collections.editor.request.RequestEditSubPanel;
import com.laker.postman.panel.collections.editor.request.sub.RequestBodyPanel;
import com.laker.postman.panel.collections.tree.CollectionTreePanel;
import com.laker.postman.panel.collections.tree.adapter.SwingCollectionTreePersistence;
import com.laker.postman.panel.collections.tree.adapter.SwingSavedResponseTreeMutation;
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
import com.laker.postman.service.variable.RequestExecutionContext;
import com.laker.postman.service.variable.RequestExecutionScope;
import com.laker.postman.test.AbstractSwingUiTest;
import org.testng.annotations.Test;

import javax.swing.JTabbedPane;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * Regression coverage for duplicating a request whose editor holds unsaved changes.
 * The tree node keeps the last saved request. Duplicate and copy actions use the open editor state.
 */
public class RequestTreeDuplicateCurrentStateTest extends AbstractSwingUiTest {

    private static final String REQUEST_ID = "duplicate-current-state-request";
    private static final String EXAMPLE_ID = "duplicate-current-state-example";
    private static final String SAVED_URL = "https://example.com/saved";
    private static final String CURRENT_URL = "https://example.com/current";
    private static final String CURRENT_METHOD = "POST";

    @Test
    public void duplicateShouldCopyCurrentEditorState() throws Exception {
        withTreeFixture(fixture -> {
            HttpRequestItem saved = requestItem(REQUEST_ID, "Saved Request", SAVED_URL);
            SavedResponse example = new SavedResponse();
            example.setId(EXAMPLE_ID);
            example.setName("Saved Example");
            saved.setResponse(new ArrayList<>(List.of(example)));

            DefaultMutableTreeNode group = fixture.addGroup(fixture.root, "Group");
            DefaultMutableTreeNode source = fixture.addRequest(group, saved);
            RequestEditSubPanel tab = fixture.openRequest(saved);
            editRequest(tab, CURRENT_URL, CURRENT_METHOD, "edited request body");

            SwingSavedResponseTreeMutation.removeSavedResponse(fixture.root, REQUEST_ID, EXAMPLE_ID)
                    .orElseThrow();
            assertEquals(source.getChildCount(), 0, "deleting the only Example should remove its tree node");

            fixture.select(source);
            fixture.coordinator.duplicateSelectedRequests();

            assertEquals(group.getChildCount(), 2, "duplicate should insert exactly one sibling");
            DefaultMutableTreeNode copiedNode = (DefaultMutableTreeNode) group.getChildAt(1);
            HttpRequestItem copy = CollectionTreeNodes.request(copiedNode).orElseThrow();
            assertEquals(copy.getUrl(), CURRENT_URL);
            assertEquals(copy.getMethod(), CURRENT_METHOD);
            assertEquals(copy.getBody(), "edited request body");
            assertNotEquals(copy.getId(), REQUEST_ID);
            assertTrue(copy.getName().startsWith("Saved Request"));
            assertNotNull(copy.getResponse(), "duplicate should carry an Examples list");
            assertTrue(copy.getResponse().isEmpty(), "duplicate should use the tree's empty Examples list");
            assertEquals(copiedNode.getChildCount(), 0, "duplicate should have no Example nodes");
            assertEquals(saved.getUrl(), SAVED_URL, "duplicating should leave the saved source URL intact");
        });
    }

    @Test
    public void copyThenPasteShouldUseEditorStateAtCopyTime() throws Exception {
        withTreeFixture(fixture -> {
            HttpRequestItem saved = requestItem("copy-and-paste-request", "Saved Request", SAVED_URL);
            DefaultMutableTreeNode sourceGroup = fixture.addGroup(fixture.root, "Source");
            DefaultMutableTreeNode source = fixture.addRequest(sourceGroup, saved);
            DefaultMutableTreeNode destination = fixture.addGroup(fixture.root, "Destination");
            RequestEditSubPanel tab = fixture.openRequest(saved);
            editRequest(tab, CURRENT_URL, CURRENT_METHOD, "copied body");

            fixture.select(source);
            fixture.coordinator.copySelectedRequests();
            editRequest(tab, "https://example.com/edited-after-copy", "PUT", "different body");

            fixture.select(destination);
            fixture.coordinator.pasteRequests();

            assertEquals(destination.getChildCount(), 1);
            HttpRequestItem pasted = CollectionTreeNodes.request((DefaultMutableTreeNode) destination.getChildAt(0))
                    .orElseThrow();
            assertEquals(pasted.getUrl(), CURRENT_URL);
            assertEquals(pasted.getMethod(), CURRENT_METHOD);
            assertEquals(pasted.getBody(), "copied body");
            assertNotEquals(pasted.getId(), saved.getId());
            assertEquals(saved.getUrl(), SAVED_URL);
        });
    }

    @Test
    public void copyAsCurlShouldUseUnsavedUrlMethodAndBody() throws Exception {
        withTreeFixture(fixture -> {
            HttpRequestItem saved = requestItem("copy-as-curl-request", "Saved Request", SAVED_URL);
            DefaultMutableTreeNode source = fixture.addRequest(fixture.addGroup(fixture.root, "Group"), saved);
            RequestEditSubPanel tab = fixture.openRequest(saved);
            String editedUrl = "https://example.com/copied-as-curl";
            String editedBody = "unsaved-curl-body";
            editRequest(tab, editedUrl, CURRENT_METHOD, editedBody);
            fixture.select(source);

            Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            Transferable previous = clipboard.getContents(null);
            try {
                fixture.coordinator.copySelectedRequestAsCurl();

                String curl = (String) clipboard.getData(DataFlavor.stringFlavor);
                assertNotNull(curl, "Copy as cURL should write a command to the clipboard");
                assertTrue(curl.startsWith("curl "), "clipboard should contain a cURL command");
                assertTrue(curl.contains("-X POST"), "cURL should use the editor method");
                assertTrue(curl.contains(editedUrl), "cURL should use the editor URL");
                assertTrue(curl.contains("--data") && curl.contains(editedBody), "cURL should use the editor body");
                assertFalse(curl.contains(SAVED_URL), "cURL should exclude the saved URL");
            } catch (UnsupportedFlavorException exception) {
                throw new AssertionError("Copy as cURL should write plain text", exception);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            } finally {
                clipboard.setContents(previous == null ? new StringSelection("") : previous, null);
            }
        });
    }

    @Test
    public void duplicateGroupShouldCopyCurrentEditorFieldsOfRequestsUnderIt() throws Exception {
        ExpectedEditorState state = new ExpectedEditorState(
                "POST",
                "https://example.com/updated?page=7",
                new HttpHeader(true, "X-Editor-Header", "editor-header-value", "Editor header description"),
                "{\"message\":\"updated\"}",
                new HttpParam(true, "page", "7", "Page number"),
                "# Updated documentation\n\nDetails from editor.",
                "pm.test('prescript', () => {});",
                "console.log('postscript');",
                "editor-bearer-token",
                12345);
        withTreeFixture(fixture -> {
            HttpRequestItem saved = requestItem("tree-copy-request", "Child Request", SAVED_URL);
            DefaultMutableTreeNode group = fixture.addGroup(fixture.root, "Group");
            fixture.addRequest(group, saved);
            openEditedRequest(fixture, saved, state);
            fixture.select(group);

            fixture.coordinator.duplicateSelectedGroup();

            assertEquals(fixture.root.getChildCount(), 2, "duplicating the group should insert one sibling group");
            DefaultMutableTreeNode copiedGroup = (DefaultMutableTreeNode) fixture.root.getChildAt(1);
            assertEquals(copiedGroup.getChildCount(), 1);
            assertCopiedEditorState(copiedRequestAt(copiedGroup, 0), saved.getId(), state, "top-level");
        });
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

        withTreeFixture(fixture -> {
            HttpRequestItem savedLevel1 = requestItem(
                    level1RequestId, "Level 1 Request", "https://example.com/level-1/saved");
            HttpRequestItem savedLevel2 = requestItem(
                    level2RequestId, "Level 2 Request", "https://example.com/level-2/saved");
            HttpRequestItem savedLevel3 = requestItem(
                    level3RequestId, "Level 3 Request", "https://example.com/level-3/saved");

            DefaultMutableTreeNode group1 = fixture.addGroup(fixture.root, "Level 1 Group");
            fixture.addRequest(group1, savedLevel1);
            DefaultMutableTreeNode group2 = fixture.addGroup(group1, "Level 2 Group");
            fixture.addRequest(group2, savedLevel2);
            DefaultMutableTreeNode group3 = fixture.addGroup(group2, "Level 3 Group");
            fixture.addRequest(group3, savedLevel3);

            openEditedRequest(fixture, savedLevel1, level1State);
            openEditedRequest(fixture, savedLevel2, level2State);
            openEditedRequest(fixture, savedLevel3, level3State);
            fixture.select(group1);
            fixture.coordinator.duplicateSelectedGroup();

            assertEquals(fixture.root.getChildCount(), 2, "duplicating the top group should insert one sibling group");
            DefaultMutableTreeNode copy1 = (DefaultMutableTreeNode) fixture.root.getChildAt(1);
            assertEquals(copy1.getChildCount(), 2, "level 1 copy should contain its request and nested group");
            DefaultMutableTreeNode copy2 = (DefaultMutableTreeNode) copy1.getChildAt(1);
            assertEquals(copy2.getChildCount(), 2, "level 2 copy should contain its request and nested group");
            DefaultMutableTreeNode copy3 = (DefaultMutableTreeNode) copy2.getChildAt(1);
            assertEquals(copy3.getChildCount(), 1, "level 3 copy should contain its request");

            assertCopiedEditorState(copiedRequestAt(copy1, 0), level1RequestId, level1State, "level 1");
            assertCopiedEditorState(copiedRequestAt(copy2, 0), level2RequestId, level2State, "level 2");
            assertCopiedEditorState(copiedRequestAt(copy3, 0), level3RequestId, level3State, "level 3");
        });
    }

    private static HttpRequestItem copiedRequestAt(DefaultMutableTreeNode group, int index) {
        return CollectionTreeNodes.request((DefaultMutableTreeNode) group.getChildAt(index)).orElseThrow();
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

    private static void editRequest(RequestEditSubPanel tab, String url, String method, String body) {
        tab.getRequestLinePanel().getMethodBox().setSelectedItem(method);
        tab.getRequestLinePanel().getUrlField().setText(url);
        RequestBodyPanel bodyPanel = requestBodyPanel(tab);
        bodyPanel.getBodyTypeComboBox().setSelectedItem(RequestBodyPanel.BODY_TYPE_RAW);
        bodyPanel.setRawBodyText(body);
    }

    private static void openEditedRequest(TreeFixture fixture, HttpRequestItem saved, ExpectedEditorState state) {
        RequestEditSubPanel tab = fixture.openRequest(saved);
        HttpRequestItem draft = requestItem(saved.getId(), saved.getName(), state.url());
        draft.setHeadersList(List.of(state.header()));
        draft.setBodyType(RequestBodyTypes.BODY_TYPE_RAW);
        draft.setBody(state.body());
        draft.setParamsList(List.of(state.param()));
        draft.setDescription(state.docs());
        draft.setPrescript(state.prescript());
        draft.setPostscript(state.postscript());
        draft.setAuthType(RequestAuthTypes.AUTH_TYPE_BEARER);
        draft.setAuthToken(state.token());
        draft.setFollowRedirects(true);
        draft.setCookieJarEnabled(false);
        draft.setProxyPolicy(HttpRequestProxyPolicy.NO_PROXY);
        draft.setHttpVersion(HttpRequestVersions.HTTP_2);
        draft.setRequestTimeoutMs(state.timeoutMs());
        tab.initPanelData(draft);
        tab.getRequestLinePanel().getMethodBox().setSelectedItem(state.method());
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

    private static RequestBodyPanel requestBodyPanel(RequestEditSubPanel tab) {
        try {
            Field viewField = RequestEditSubPanel.class.getDeclaredField("view");
            viewField.setAccessible(true);
            Object view = viewField.get(tab);
            Field bodyField = view.getClass().getDeclaredField("requestBodyPanel");
            bodyField.setAccessible(true);
            return (RequestBodyPanel) bodyField.get(view);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Failed to access the request body editor", exception);
        }
    }

    private static void withTreeFixture(Consumer<TreeFixture> test) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                Path file = Files.createTempFile("collection-copy-current-state-", ".json");
                try (TreeFixture fixture = new TreeFixture(file)) {
                    test.accept(fixture);
                } finally {
                    Files.deleteIfExists(file);
                }
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
    }

    private static final class TreeFixture implements AutoCloseable {
        private final DefaultMutableTreeNode root = new DefaultMutableTreeNode(CollectionTreePanel.ROOT);
        private final DefaultTreeModel model = new DefaultTreeModel(root);
        private final JTree tree = new JTree(model);
        private final List<Component> originalTabs = new ArrayList<>();
        private final RequestExecutionScope previousScope = RequestExecutionContext.getCurrentScope();
        private final RequestEditorPanel editor = UiSingletonFactory.getInstance(RequestEditorPanel.class);
        private final JTabbedPane tabs = editor.getTabbedPane();
        private final Component previousSelection = tabs.getSelectedComponent();
        private final RequestTreeCoordinator coordinator;

        private TreeFixture(Path file) {
            for (int index = 0; index < tabs.getTabCount(); index++) {
                originalTabs.add(tabs.getComponentAt(index));
            }
            FixturePanel panel;
            UiSingletonPanel.setFactoryCreationAllowed(true);
            try {
                panel = new FixturePanel(tree, model, root,
                        new SwingCollectionTreePersistence(file.toString(), root, model));
            } finally {
                UiSingletonPanel.setFactoryCreationAllowed(false);
            }
            coordinator = new RequestTreeCoordinator(tree, panel);
        }

        private DefaultMutableTreeNode addGroup(DefaultMutableTreeNode parent, String name) {
            DefaultMutableTreeNode group = CollectionTreeNodes.groupNode(new RequestGroup(name));
            model.insertNodeInto(group, parent, parent.getChildCount());
            return group;
        }

        private DefaultMutableTreeNode addRequest(DefaultMutableTreeNode parent, HttpRequestItem item) {
            DefaultMutableTreeNode request = CollectionTreeNodes.requestNodeWithExamples(item);
            model.insertNodeInto(request, parent, parent.getChildCount());
            return request;
        }

        private RequestEditSubPanel openRequest(HttpRequestItem item) {
            editor.showOrCreateTab(item);
            Component selected = tabs.getSelectedComponent();
            assertTrue(selected instanceof RequestEditSubPanel && !originalTabs.contains(selected),
                    "the fixture should open its own request tab");
            return (RequestEditSubPanel) selected;
        }

        private void select(DefaultMutableTreeNode node) {
            tree.setSelectionPath(new TreePath(node.getPath()));
        }

        @Override
        public void close() {
            try {
                for (int index = tabs.getTabCount() - 1; index >= 0; index--) {
                    if (!originalTabs.contains(tabs.getComponentAt(index))) {
                        editor.removeTabAtWithCleanup(index);
                    }
                }
                if (previousSelection == null) {
                    tabs.setSelectedIndex(-1);
                } else {
                    tabs.setSelectedComponent(previousSelection);
                }
            } finally {
                if (previousScope == null) {
                    RequestExecutionContext.clearCurrentScope();
                } else {
                    RequestExecutionContext.setCurrentScope(previousScope);
                }
            }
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
