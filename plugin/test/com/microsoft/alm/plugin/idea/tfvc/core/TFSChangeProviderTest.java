// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.changes.ChangeListManager;
import com.intellij.openapi.vcs.changes.ChangeListManagerGate;
import com.intellij.openapi.vcs.changes.ChangelistBuilder;
import com.intellij.openapi.vcs.changes.VcsDirtyScope;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.exceptions.WorkspaceCouldNotBeDeterminedException;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TFVCUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;
import org.mockito.stubbing.OngoingStubbing;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.Silent.class)
public class TFSChangeProviderTest extends IdeaAbstractTest {
    private static final String ROOT = "/project";
    private static final String FILE = "/project/missing.txt";

    @Mock
    private Project project;

    @Mock
    private TFSVcs vcs;

    @Mock
    private ServerContext serverContext;

    @Mock
    private TfvcClient client;

    @Mock
    private VcsDirtyScope dirtyScope;

    @Mock
    private ChangelistBuilder builder;

    @Mock
    private ProgressIndicator progress;

    @Mock
    private ChangeListManagerGate gate;

    @Mock
    private ChangeListManager changeListManager;

    @Mock
    private MockedStatic<ChangeListManager> changeListManagerStatic;

    @Mock
    private MockedStatic<TfvcClient> clientStatic;

    @Mock
    private MockedStatic<TFVCUtil> tfvcUtilStatic;

    private TFSChangeProvider provider;

    @Before
    public void setUp() {
        when(vcs.getProject()).thenReturn(project);
        when(vcs.getServerContext(anyBoolean())).thenReturn(serverContext);
        clientStatic.when(TfvcClient::getInstance).thenReturn(client);
        changeListManagerStatic.when(() -> ChangeListManager.getInstance(project)).thenReturn(changeListManager);
        FilePath root = VersionControlPath.getFilePath(ROOT, true);
        when(dirtyScope.getRecursivelyDirtyDirectories()).thenReturn(Collections.singleton(root));
        when(dirtyScope.getDirtyFiles()).thenReturn(Collections.emptySet());
        tfvcUtilStatic.when(() -> TFVCUtil.filterValidTFVCPaths(eq(project), anyCollection()))
                .thenReturn(Collections.singletonList(ROOT));

        provider = new TFSChangeProvider(vcs);
    }

    @Test
    public void changesAreReported() throws VcsException {
        PendingChange missingFile = new PendingChange(
                "$/project/missing.txt", FILE, "5", "owner", "date", "none", "edit", "workspace", "computer", false, null);
        whenStatusRequested().thenReturn(Collections.singletonList(missingFile));

        getChanges();

        verify(builder).processLocallyDeletedFile(VersionControlPath.getFilePath(FILE, false));
    }

    /**
     * An empty list would mean that there are no changes, and the ones made by the user would disappear. The platform
     * keeps the previous list and shows the reason if it gets a VcsException.
     */
    @Test
    public void failureIsNotAnEmptyListOfChanges() {
        RuntimeException reason = new RuntimeException("TF30063: You are not authorized to access the server.");
        whenStatusRequested().thenThrow(new RuntimeException(new ExecutionException(reason)));

        VcsException exception = assertThrows(VcsException.class, this::getChanges);

        assertEquals("TF30063: You are not authorized to access the server.", exception.getMessage());
        verifyNoInteractions(builder);
    }

    /** Any other exception would be shown by the IDE as its own internal error. */
    @Test
    public void unknownWorkspaceIsAnErrorOfTheStatus() {
        tfvcUtilStatic.when(() -> TFVCUtil.filterValidTFVCPaths(eq(project), anyCollection()))
                .thenThrow(new WorkspaceCouldNotBeDeterminedException());

        assertThrows(VcsException.class, this::getChanges);
    }

    @Test
    public void cancellationIsNotAnError() {
        ProcessCanceledException cancellation = new ProcessCanceledException();
        whenStatusRequested().thenThrow(cancellation);

        assertSame(cancellation, assertThrows(ProcessCanceledException.class, this::getChanges));
    }

    /** The classic client returns null if it could not show its license agreement. */
    @Test
    public void nothingIsReportedUntilTheLicenseIsAccepted() throws VcsException {
        whenStatusRequested().thenReturn(null);

        getChanges();

        verifyNoInteractions(builder);
    }

    private OngoingStubbing<List<PendingChange>> whenStatusRequested() {
        return when(client.getStatusForFiles(any(), any(), anyList()));
    }

    private void getChanges() throws VcsException {
        provider.getChanges(dirtyScope, builder, progress, gate);
    }
}
