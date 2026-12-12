package com.laker.postman.panel.collections.tree.coordinator;

import com.laker.postman.collection.model.RequestGroup;
import com.laker.postman.common.UiSingletonFactory;
import com.laker.postman.common.UiSingletonPanel;
import com.laker.postman.panel.collections.editor.RequestEditorPanel;
import com.laker.postman.panel.collections.editor.request.RequestEditSubPanel;
import com.laker.postman.panel.collections.tree.CollectionTreePanel;
import com.laker.postman.panel.collections.tree.adapter.SwingCollectionTreePersistence;
import com.laker.postman.request.model.HttpRequestItem;
import com.laker.postman.request.model.RequestItemProtocolEnum;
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
import java.nio.file.Files;
import java.nio.file.Path;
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
    private static final String SAVED_URL = "https://example.com/saved";
    private static final String CURRENT_URL = "https://example.com/current";

    @Test
    public void duplicateShouldCopyCurrentEditorState() throws Exception {
        AtomicReference<HttpRequestItem> duplicateRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Path file = null;
            JFrame frame = null;
            RequestEditorPanel editor = null;
            try {
                file = Files.createTempFile("duplicate-current-state-", ".json");

                HttpRequestItem saved = new HttpRequestItem();
                saved.setId(REQUEST_ID);
                saved.setName("Saved Request");
                saved.setMethod("GET");
                saved.setUrl(SAVED_URL);
                saved.setProtocol(RequestItemProtocolEnum.HTTP);

                DefaultMutableTreeNode root = new DefaultMutableTreeNode(CollectionTreePanel.ROOT);
                DefaultMutableTreeNode groupNode = CollectionTreeNodes.groupNode(new RequestGroup("Group"));
                DefaultMutableTreeNode requestNode = CollectionTreeNodes.requestNode(saved);
                groupNode.add(requestNode);
                root.add(groupNode);
                DefaultTreeModel model = new DefaultTreeModel(root);

                editor = UiSingletonFactory.getInstance(RequestEditorPanel.class);
                editor.getTabbedPane().removeAll();
                RequestEditSubPanel tab = new RequestEditSubPanel(REQUEST_ID, saved.getProtocol());
                tab.initPanelData(saved);
                tab.getRequestLinePanel().getUrlField().setText(CURRENT_URL);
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
                tree.setSelectionPath(new TreePath(requestNode.getPath()));

                coordinator.duplicateSelectedRequests();

                assertEquals(groupNode.getChildCount(), 2, "duplicate should insert exactly one sibling");
                DefaultMutableTreeNode copyNode = (DefaultMutableTreeNode) groupNode.getChildAt(1);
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
        assertNotEquals(duplicate.getId(), REQUEST_ID, "duplicate must get a new request id");
        assertTrue(duplicate.getName().startsWith("Saved Request"),
                "duplicate should keep the current request name with a copy suffix");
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
