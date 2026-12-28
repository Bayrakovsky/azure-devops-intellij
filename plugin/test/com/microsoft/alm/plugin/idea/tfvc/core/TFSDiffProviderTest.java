// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.LocalFilePath;
import com.intellij.openapi.vcs.diff.ItemLatestState;
import com.intellij.openapi.vcs.history.VcsRevisionNumber;
import com.microsoft.alm.core.webapi.model.TeamProjectReference;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.context.rest.TfvcHttpClientEx;
import com.microsoft.alm.plugin.context.rest.VersionControlRecursionTypeCaseSensitive;
import com.microsoft.alm.plugin.external.models.Workspace;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsRevisionNumber;
import com.microsoft.alm.sourcecontrol.webapi.model.TfvcItem;
import com.microsoft.alm.sourcecontrol.webapi.model.TfvcVersionDescriptor;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Collections;
import java.util.Date;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class TFSDiffProviderTest extends IdeaAbstractTest {
    private static final FilePath FILE = new LocalFilePath("/path/project/file.txt", false);
    private static final UUID TEAM_PROJECT = UUID.randomUUID();

    @Mock
    private Project project;
    @Mock
    private TFSVcs vcs;
    @Mock
    private ServerContext serverContext;
    @Mock
    private TfvcHttpClientEx tfvcClient;
    @Mock
    private MockedStatic<TFSVcs> vcsStatic;
    @Mock
    private MockedStatic<TfvcWorkspaceLocator> workspaceLocatorStatic;

    @Before
    public void setUp() {
        final TeamProjectReference teamProject = new TeamProjectReference();
        teamProject.setId(TEAM_PROJECT);
        when(serverContext.getTeamProjectReference()).thenReturn(teamProject);
        when(serverContext.getTfvcHttpClient()).thenReturn(tfvcClient);
        when(vcs.getServerContext(true)).thenReturn(serverContext);
        vcsStatic.when(() -> TFSVcs.getInstance(project)).thenReturn(vcs);
        workspaceLocatorStatic.when(() -> TfvcWorkspaceLocator.getPartialWorkspace(project, false)).thenReturn(
                new Workspace("server", "name", "computer", "owner", "", Collections.singletonList(
                        new Workspace.Mapping("$/Proj", "/path/project", false))));
    }

    @Test
    public void lastRevisionOfFile() {
        final TfvcItem item = new TfvcItem();
        item.setChangesetVersion(42);
        item.setChangeDate(new Date());
        when(tfvcClient.getItems(eq(TEAM_PROJECT), eq("$/Proj/file.txt"),
                eq(VersionControlRecursionTypeCaseSensitive.NONE), any(TfvcVersionDescriptor.class)))
                .thenReturn(Collections.singletonList(item));

        final ItemLatestState state = new TFSDiffProvider(project).getLastRevision(FILE);
        assertTrue(state.isItemExists());
        assertEquals("42", ((TfsRevisionNumber) state.getNumber()).getChangesetString());
    }

    /** This is how the client library reports an unknown type of error, and there it knows no types at all. */
    @Test
    public void fileIsNotOnServer() {
        when(tfvcClient.getItems(eq(TEAM_PROJECT), eq("$/Proj/file.txt"),
                eq(VersionControlRecursionTypeCaseSensitive.NONE), any(TfvcVersionDescriptor.class)))
                .thenThrow(new AssertionError("Unexpected exception type: ItemNotFoundException"));

        final ItemLatestState state = new TFSDiffProvider(project).getLastRevision(FILE);
        assertFalse(state.isItemExists());
        assertEquals(VcsRevisionNumber.NULL, state.getNumber());
    }
}
