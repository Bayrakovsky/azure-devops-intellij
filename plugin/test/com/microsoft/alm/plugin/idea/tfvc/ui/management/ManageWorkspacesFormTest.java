// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.ui.management;

import com.intellij.testFramework.EdtRule;
import com.intellij.testFramework.RunsInEdt;
import com.microsoft.alm.plugin.external.models.Server;
import com.microsoft.alm.plugin.external.models.Workspace;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.ui.common.treetable.ContentProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import javax.swing.JTable;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * The tree of the form may only be used in the UI thread. On Linux (CI) the platform checks it, in tests on macOS it
 * doesn't.
 */
@RunsInEdt
public class ManageWorkspacesFormTest extends IdeaAbstractTest {
    @Rule
    public final EdtRule edtRule = new EdtRule();

    private final Workspace workspace = new Workspace(
            "http://server:8080/tfs", "workspace", "computer", "owner", "", Collections.<Workspace.Mapping>emptyList());
    private final Server server = new Server("http://server:8080/tfs", Collections.singletonList(workspace));
    private final List<String> commands = new ArrayList<>();

    private ManageWorkspacesForm form;
    private JTable table;

    @Before
    public void setUp() {
        form = new ManageWorkspacesForm(new ContentProvider<>() {
            @Override
            public Collection<?> getRoots() {
                return Collections.singletonList(server);
            }

            @Override
            public Collection<?> getChildren(@NotNull final Object parent) {
                return parent == server ? server.getWorkspaces() : Collections.emptyList();
            }
        });
        form.setShowWorkspaces(true);
        form.addActionListener(event -> commands.add(event.getActionCommand()));
        table = (JTable) form.getPreferredFocusedComponent();
    }

    @Test
    public void doubleClickOpensWorkspace() {
        doubleClick(1);

        assertEquals(workspace, form.getSelectedWorkspace());
        assertEquals(Collections.singletonList(ManageWorkspacesForm.CMD_EDIT_WORKSPACE), commands);
    }

    /**
     * A double click on a server expands or collapses it: there is no workspace to edit.
     */
    @Test
    public void doubleClickOnServerDoesNotEditWorkspace() {
        doubleClick(0);

        assertEquals(server, form.getSelectedServer());
        assertEquals(Collections.emptyList(), commands);
    }

    private void doubleClick(final int row) {
        table.setRowSelectionInterval(row, row);
        final MouseEvent event = new MouseEvent(table, MouseEvent.MOUSE_CLICKED, 0, 0, 1, 1, 2, false);
        for (final MouseListener listener : table.getMouseListeners()) {
            listener.mouseClicked(event);
        }
    }
}
