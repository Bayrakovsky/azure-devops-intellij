// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.git.ui.pullrequest;

import com.intellij.ui.SimpleColoredComponent;
import com.intellij.util.ui.UIUtil;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import org.junit.Test;

import javax.swing.JTree;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PRTreeCellRendererTest extends IdeaAbstractTest {
    /**
     * The colour of the selected text depends on the theme: a fixed one can't be read on the background of some themes.
     */
    @Test
    public void selectedGroupUsesColorOfTheme() {
        final SimpleColoredComponent component = (SimpleColoredComponent) new PRTreeCellRenderer().getTreeCellRendererComponent(
                new JTree(), new PRTreeNode("Requested by me"), true, true, false, 0, true);

        final SimpleColoredComponent.ColoredIterator fragments = component.iterator();
        assertTrue(fragments.hasNext());
        while (fragments.hasNext()) {
            final String text = fragments.next();
            if (!text.trim().isEmpty()) {
                assertEquals(text, UIUtil.getTreeSelectionForeground(true).getRGB(), fragments.getTextAttributes().getFgColor().getRGB());
            }
        }
    }
}
