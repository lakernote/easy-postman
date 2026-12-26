package com.laker.postman.common.component.tree;

import com.laker.postman.common.constants.ThemeColors;
import com.laker.postman.collection.model.RequestGroup;
import com.laker.postman.common.component.HttpRequestDisplayMetadata;
import com.laker.postman.request.model.HttpRequestItem;
import com.laker.postman.request.model.SavedResponse;
import com.laker.postman.service.collections.CollectionTreeNodes;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import javax.swing.*;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;

import static com.laker.postman.test.ThemeTokenTestSupport.remember;
import static com.laker.postman.test.ThemeTokenTestSupport.restore;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class RequestTreeCellRendererThemeTest {
    private Map<String, Object> previousThemeTokens;

    @BeforeMethod
    public void rememberThemeTokens() {
        previousThemeTokens = remember(ThemeColors.TEXT_PRIMARY);
    }

    @AfterMethod
    public void tearDown() {
        restore(previousThemeTokens);
    }

    @Test
    public void groupNodeTextShouldUseSemanticTextPrimaryColor() {
        UIManager.put(ThemeColors.TEXT_PRIMARY, new Color(1, 2, 3));
        DefaultMutableTreeNode groupNode = CollectionTreeNodes.groupNode(new RequestGroup("Workspace"));

        RequestTreeCellRenderer renderer = new RequestTreeCellRenderer();
        renderer.getTreeCellRendererComponent(new JTree(groupNode), groupNode, false, false, true, 0, false);

        assertEquals(renderer.getText(), "Workspace");
        assertEquals(renderer.textSegments().get(0).color(), new Color(1, 2, 3));
    }

    @Test
    public void rowsShouldNeverBuildSwingHtmlViews() {
        HttpRequestItem request = new HttpRequestItem();
        request.setMethod("DELETE");
        request.setName("<html><b>remove</b> & go");
        SavedResponse saved = new SavedResponse();
        saved.setName("<html>ok");
        saved.setCode(404);
        RequestTreeCellRenderer renderer = new RequestTreeCellRenderer();

        for (DefaultMutableTreeNode node : List.of(
                CollectionTreeNodes.groupNode(new RequestGroup("<html>group")),
                CollectionTreeNodes.requestNode(request),
                CollectionTreeNodes.savedResponseNode(saved))) {
            render(renderer, node);
            assertNull(renderer.getClientProperty(BasicHTML.propertyKey));
        }

        render(renderer, CollectionTreeNodes.requestNode(request));
        assertEquals(renderer.getText(), "DEL <html><b>remove</b> & go");
        assertEquals(renderer.textSegments().get(0).color(), HttpRequestDisplayMetadata.methodColor("DELETE"));
    }

    @Test
    public void hoverPaddingShouldNotLeakIntoOtherRows() {
        DefaultMutableTreeNode group = CollectionTreeNodes.groupNode(new RequestGroup("Group"));
        RequestTreeCellRenderer renderer = new RequestTreeCellRenderer();
        render(renderer, group);
        Insets normal = renderer.getInsets();

        renderer.setHoveredRow(0);
        render(renderer, group);
        Insets hovered = renderer.getInsets();
        assertEquals(hovered.left, normal.left);
        assertTrue(hovered.right >= normal.right + RequestTreeCellRenderer.ADD_BUTTON_WIDTH
                + RequestTreeCellRenderer.MORE_BUTTON_WIDTH);

        renderer.setHoveredRow(-1);
        render(renderer, group);
        assertEquals(renderer.getInsets(), normal);
    }

    @Test
    public void longNamesShouldStayInsideTheRowAndClearOfHoverButtons() {
        UIManager.put(ThemeColors.TEXT_PRIMARY, new Color(255, 0, 0));
        RequestTreeCellRenderer renderer = new RequestTreeCellRenderer();
        renderer.setHoveredRow(0);
        render(renderer, CollectionTreeNodes.groupNode(new RequestGroup("W".repeat(200))));
        renderer.setIcon(null);
        renderer.setSize(200, 28);

        BufferedImage image = new BufferedImage(200, 28, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        renderer.paintSegments(g2);
        g2.dispose();

        int rightmost = -1;
        for (int x = 0; x < image.getWidth(); x++) {
            for (int y = 0; y < image.getHeight(); y++) {
                if ((image.getRGB(x, y) >>> 24) != 0) {
                    rightmost = x;
                }
            }
        }
        assertTrue(rightmost > 100, "text should be painted");
        assertTrue(rightmost < 200 - RequestTreeCellRenderer.ADD_BUTTON_WIDTH
                - RequestTreeCellRenderer.MORE_BUTTON_WIDTH, "text overlaps hover buttons: " + rightmost);
    }

    private static void render(RequestTreeCellRenderer renderer, DefaultMutableTreeNode node) {
        renderer.getTreeCellRendererComponent(new JTree(node), node, false, false, true, 0, false);
    }
}
