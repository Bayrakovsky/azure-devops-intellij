// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.changes.VcsDirtyScopeManager;
import com.intellij.openapi.vcs.rollback.RollbackProgressListener;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import com.microsoft.tfs.model.connector.TfsLocalPath;
import com.microsoft.tfs.model.connector.TfsPath;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Rollback of the files deleted without TFVC, i.e. of the "locally deleted" ones.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class TFSRollbackEnvironmentMissingFilesTest extends IdeaAbstractTest {
    private static final String DIRECTORY = "/project/directory";
    private static final String FILE_1 = "/project/directory/1.txt";
    private static final String FILE_2 = "/project/directory/2.txt";

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Mock
    private Project project;

    @Mock
    private TFSVcs vcs;

    @Mock
    private ServerContext serverContext;

    @Mock
    private TfvcClient client;

    @Mock
    private VcsDirtyScopeManager dirtyScopeManager;

    @Mock
    private MockedStatic<TfvcClient> clientStatic;

    @Mock
    private MockedStatic<VcsDirtyScopeManager> dirtyScopeManagerStatic;

    @Before
    public void setUp() {
        when(vcs.getServerContext(anyBoolean())).thenReturn(serverContext);
        clientStatic.when(TfvcClient::getInstance).thenReturn(client);
        dirtyScopeManagerStatic.when(() -> VcsDirtyScopeManager.getInstance(project)).thenReturn(dirtyScopeManager);
        when(client.deleteFilesRecursively(any(), any(), anyList())).thenReturn(new TfvcDeleteResult());
        when(client.undoLocalChanges(any(), any(), anyList())).thenReturn(Collections.emptyList());
    }

    /** Only an undone deletion returns the version the workspace had, and not the latest one from the server. */
    @Test
    public void missingFilesAreDeletedAndRestoredFromTheWorkspaceVersion() {
        mockStatus(missing(FILE_1), missing(FILE_2));

        assertEquals(Collections.emptyList(), rollback(FILE_1, FILE_2));

        InOrder order = inOrder(client);
        order.verify(client).deleteFilesRecursively(project, serverContext, items(FILE_1, FILE_2));
        order.verify(client).undoLocalChanges(project, serverContext, items(FILE_1, FILE_2));
        order.verifyNoMoreInteractions();
    }

    @Test
    public void missingDirectoryIsRestoredWithItsContent() {
        mockStatus(missing(DIRECTORY), missing(FILE_1), missing(FILE_2));

        assertEquals(Collections.emptyList(), rollback(DIRECTORY));

        verify(client).deleteFilesRecursively(project, serverContext, items(DIRECTORY));
        verify(client).undoLocalChanges(project, serverContext, items(DIRECTORY));
        verify(dirtyScopeManager).dirDirtyRecursively(filePath(DIRECTORY));
    }

    /** There is nothing to get from the server: TFVC refuses to touch a file with pending changes. */
    @Test
    public void changesOfMissingFilesAreUndone() {
        mockStatus(change(FILE_1, "edit"), change(FILE_2, "add"));

        assertEquals(Collections.emptyList(), rollback(FILE_1, FILE_2));

        verify(client).undoLocalChanges(project, serverContext, items(FILE_1, FILE_2));
        verify(client, never()).deleteFilesRecursively(any(), any(), anyList());
    }

    @Test
    public void changesInsideOfMissingDirectoryAreUndoneBeforeItsDeletion() {
        mockStatus(missing(DIRECTORY), change(FILE_1, "edit"), missing(FILE_2));

        assertEquals(Collections.emptyList(), rollback(DIRECTORY));

        InOrder order = inOrder(client);
        order.verify(client).undoLocalChanges(project, serverContext, items(FILE_1));
        order.verify(client).deleteFilesRecursively(project, serverContext, items(DIRECTORY));
        order.verify(client).undoLocalChanges(project, serverContext, items(DIRECTORY));
    }

    @Test
    public void existingFilesAreLeftAlone() throws IOException {
        String existingFile = temporaryFolder.newFile("existing.txt").getAbsolutePath();
        String directory = temporaryFolder.getRoot().getAbsolutePath();
        mockStatus(change(existingFile, "edit"), change(directory + "/deleted.txt", "delete"));

        assertEquals(Collections.emptyList(), rollback(directory));

        verify(client, never()).undoLocalChanges(any(), any(), anyList());
        verify(client, never()).deleteFilesRecursively(any(), any(), anyList());
    }

    @Test
    public void reasonOfFailedDeletionIsShown() {
        mockStatus(missing(FILE_1), missing(FILE_2));
        when(client.deleteFilesRecursively(any(), any(), anyList())).thenReturn(new TfvcDeleteResult(
                Collections.emptyList(), Collections.emptyList(), Collections.singletonList("TF10141: No access.")));

        assertEquals(
                Collections.singletonList("Error occurred when trying to delete files:\nTF10141: No access."),
                rollback(FILE_1, FILE_2));

        verify(client).undoLocalChanges(project, serverContext, items(FILE_1, FILE_2));
    }

    @Test
    public void reasonOfFailedUndoIsShown() {
        mockStatus(missing(FILE_1));
        when(client.undoLocalChanges(any(), any(), anyList())).thenThrow(new RuntimeException("TF400324: No connection."));

        assertEquals(Collections.singletonList("TF400324: No connection."), rollback(FILE_1));
    }

    private List<String> rollback(String... paths) {
        List<VcsException> errors = new ArrayList<>();
        new TFSRollbackEnvironment(vcs, project).rollbackMissingFileDeletion(
                Arrays.stream(paths).map(TFSRollbackEnvironmentMissingFilesTest::filePath).collect(Collectors.toList()),
                errors,
                mock(RollbackProgressListener.class));
        return errors.stream().map(error -> error.getMessage()).collect(Collectors.toList());
    }

    /** The status of a directory includes the changes of everything inside of it. */
    private void mockStatus(PendingChange... changes) {
        when(client.getStatusForFiles(any(), any(), anyList())).thenAnswer(invocation -> {
            List<String> paths = invocation.getArgument(2);
            return Arrays.stream(changes)
                    .filter(change -> paths.stream().anyMatch(
                            path -> (change.getLocalItem() + "/").startsWith(path + "/")))
                    .collect(Collectors.toList());
        });
    }

    private static List<TfsPath> items(String... paths) {
        return Arrays.stream(paths).map(TfsLocalPath::new).collect(Collectors.toList());
    }

    private static FilePath filePath(String path) {
        return VersionControlPath.getFilePath(path, false);
    }

    private static PendingChange missing(String path) {
        return new PendingChange("$" + path, path, "5", "owner", "date", "none", "delete", "workspace", "computer",
                true, "$" + path);
    }

    private static PendingChange change(String path, String changeType) {
        return new PendingChange("$" + path, path, "5", "owner", "date", "none", changeType, "workspace", "computer",
                false, "$" + path);
    }
}
