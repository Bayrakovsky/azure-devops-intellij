// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core.tfs.operations;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.changes.VcsDirtyScopeManager;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcClient;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcDeleteResult;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import com.microsoft.tfs.model.connector.TfsLocalPath;
import com.microsoft.tfs.model.connector.TfsPath;
import com.microsoft.tfs.model.connector.TfsServerPath;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Answers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The files are already missing on the disk: the IDE calls this operation for "locally deleted" files.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class ScheduleForDeletionTest extends IdeaAbstractTest {
    private static final String DIRECTORY = "/project/directory";
    private static final String FILE_1 = "/project/directory/1.txt";
    private static final String FILE_2 = "/project/directory/2.txt";

    @Mock
    private Project project;

    @Mock
    private ServerContext serverContext;

    @Mock
    private TfvcClient client;

    @Mock
    private VcsDirtyScopeManager dirtyScopeManager;

    @Mock
    private MockedStatic<TfvcClient> clientStatic;

    @Mock(answer = Answers.CALLS_REAL_METHODS)
    private MockedStatic<TFSVcs> vcsStatic;

    @Mock
    private MockedStatic<VcsDirtyScopeManager> dirtyScopeManagerStatic;

    @Before
    public void setUp() {
        TFSVcs vcs = mock(TFSVcs.class);
        when(vcs.getServerContext(anyBoolean())).thenReturn(serverContext);
        vcsStatic.when(() -> TFSVcs.getInstance(project)).thenReturn(vcs);
        clientStatic.when(TfvcClient::getInstance).thenReturn(client);
        dirtyScopeManagerStatic.when(() -> VcsDirtyScopeManager.getInstance(project)).thenReturn(dirtyScopeManager);
        when(client.deleteFilesRecursively(any(), any(), anyList())).thenReturn(new TfvcDeleteResult());
    }

    @Test
    public void missingFilesAreDeletedAtOnce() {
        mockStatus(missing(FILE_1), missing(FILE_2));

        assertNoErrors(execute(FILE_1, FILE_2));

        verify(client, times(1)).getStatusForFiles(any(), any(), anyList());
        verifyDeleted(new TfsLocalPath(FILE_1), new TfsLocalPath(FILE_2));
        verify(client, never()).undoLocalChanges(any(), any(), anyList());
        verify(dirtyScopeManager).dirDirtyRecursively(filePath(FILE_1));
        verify(dirtyScopeManager).dirDirtyRecursively(filePath(FILE_2));
    }

    /** TFVC deletes a directory with everything in it, and then fails to delete the same files once more. */
    @Test
    public void filesOfMissingDirectoryAreDeletedTogetherWithIt() {
        mockStatus(missing(DIRECTORY), missing(FILE_1), missing(FILE_2));

        assertNoErrors(execute(FILE_1, DIRECTORY, FILE_2));

        verifyDeleted(new TfsLocalPath(DIRECTORY));
    }

    @Test
    public void similarNamesDoNotMeanAnItemInsideOfDirectory() {
        mockStatus(missing(DIRECTORY), missing(DIRECTORY + "2"));

        assertNoErrors(execute(DIRECTORY, DIRECTORY + "2"));

        verifyDeleted(new TfsLocalPath(DIRECTORY), new TfsLocalPath(DIRECTORY + "2"));
    }

    @Test
    public void changesOfMissingFileAreUndoneFirst() {
        mockStatus(change(FILE_1, "edit", "$/project/directory/1.txt"));

        assertNoErrors(execute(FILE_1));

        InOrder order = inOrder(client);
        order.verify(client).undoLocalChanges(project, serverContext, Collections.singletonList(new TfsLocalPath(FILE_1)));
        order.verify(client).deleteFilesRecursively(project, serverContext, Collections.singletonList(new TfsLocalPath(FILE_1)));
    }

    @Test
    public void missingAddedFileIsOnlyUndone() {
        mockStatus(change(FILE_1, "add", null));

        assertNoErrors(execute(FILE_1));

        verify(client).undoLocalChanges(project, serverContext, Collections.singletonList(new TfsLocalPath(FILE_1)));
        verify(client, never()).deleteFilesRecursively(any(), any(), anyList());
    }

    @Test
    public void missingRenamedFileIsDeletedAtItsOldPlace() {
        mockStatus(change(FILE_1, "rename", "$/project/old.txt"));

        assertNoErrors(execute(FILE_1));

        verify(client).undoLocalChanges(project, serverContext, Collections.singletonList(new TfsLocalPath(FILE_1)));
        verifyDeleted(new TfsServerPath("workspace", "$/project/old.txt"));
    }

    @Test
    public void failureIsShownWithItsReason() {
        mockStatus(missing(FILE_1));
        when(client.deleteFilesRecursively(any(), any(), anyList())).thenReturn(new TfvcDeleteResult(
                Collections.emptyList(), Collections.emptyList(), Collections.singletonList("TF10141: No access.")));

        Collection<VcsException> errors = execute(FILE_1);

        assertEquals(1, errors.size());
        assertEquals(
                "Error occurred when trying to delete files:\nTF10141: No access.",
                errors.iterator().next().getMessage());
    }

    private Collection<VcsException> execute(String... paths) {
        List<FilePath> files = Arrays.stream(paths).map(ScheduleForDeletionTest::filePath).collect(Collectors.toList());
        return ScheduleForDeletion.execute(project, files);
    }

    /** The status of a directory includes the changes of everything inside of it. */
    private void mockStatus(PendingChange... changes) {
        when(client.getStatusForFiles(any(), any(), anyList())).thenAnswer(invocation -> {
            List<String> paths = invocation.getArgument(2);
            List<PendingChange> result = new ArrayList<>();
            for (PendingChange change : changes) {
                String item = change.getLocalItem();
                if (paths.stream().anyMatch(path -> item.equals(path) || item.startsWith(path + "/"))) {
                    result.add(change);
                }
            }
            return result;
        });
    }

    private void verifyDeleted(TfsPath... items) {
        verify(client).deleteFilesRecursively(project, serverContext, Arrays.asList(items));
    }

    private static void assertNoErrors(Collection<VcsException> errors) {
        assertEquals(Collections.emptyList(), new ArrayList<>(errors));
    }

    private static FilePath filePath(String path) {
        return VersionControlPath.getFilePath(path, false);
    }

    private static PendingChange missing(String path) {
        return new PendingChange("$" + path, path, "0", "owner", "date", "none", "delete", "workspace", "computer",
                true, "$" + path);
    }

    private static PendingChange change(String path, String changeType, String sourceItem) {
        return new PendingChange("$" + path, path, "5", "owner", "date", "none", changeType, "workspace", "computer",
                false, sourceItem);
    }
}
