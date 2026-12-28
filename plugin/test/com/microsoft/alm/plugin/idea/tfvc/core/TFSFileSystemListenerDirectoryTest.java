// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.intellij.openapi.command.undo.DocumentReference;
import com.intellij.openapi.command.undo.DocumentReferenceManager;
import com.intellij.openapi.command.undo.UndoManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.LocalFilePath;
import com.intellij.openapi.vcs.VcsShowConfirmationOption;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.external.models.ServerStatusType;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.utils.VcsHelper;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TFVCUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import com.microsoft.tfs.model.connector.TfsLocalPath;
import com.microsoft.tfs.model.connector.TfsPath;
import com.microsoft.tfs.model.connector.TfsServerPath;
import com.microsoft.tfs.model.connector.TfvcRenameResult;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Directory operations. TFVC reports the changes of a directory for the files inside of it, and touches only versioned
 * files on the disk, so these tests use real directories.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class TFSFileSystemListenerDirectoryTest extends IdeaAbstractTest {
    private static final String WORKSPACE = "workspace";
    private static final TfvcRenameResult RENAMED = new TfvcRenameResult(true, false, Collections.emptyList());
    private static final TfvcRenameResult NOT_FOUND = new TfvcRenameResult(false, true, Collections.emptyList());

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
    private VirtualFile virtualDirectory;
    @Mock
    private VcsShowConfirmationOption deleteConfirmation;

    @Mock
    private MockedStatic<LocalFileSystem> localFileSystemStatic;
    @Mock
    private MockedStatic<TfvcClient> tfvcClientStatic;
    @Mock
    private MockedStatic<TFVCUtil> tfvcUtilStatic;
    @Mock
    private MockedStatic<VcsHelper> vcsHelperStatic;
    @Mock
    private MockedStatic<VersionControlPath> versionControlPathStatic;
    @Mock
    private MockedStatic<DocumentReferenceManager> documentReferenceManagerStatic;
    @Mock
    private MockedStatic<UndoManager> undoManagerStatic;

    private Path directory;
    private Path renamed;
    private TFSFileSystemListener listener;

    @Before
    public void setUp() throws IOException {
        directory = temporaryFolder.newFolder("directory").toPath().toRealPath();
        renamed = directory.resolveSibling("renamed");

        localFileSystemStatic.when(LocalFileSystem::getInstance).thenReturn(mock(LocalFileSystem.class));
        tfvcClientStatic.when(TfvcClient::getInstance).thenReturn(client);
        tfvcUtilStatic.when(() -> TFVCUtil.isInvalidTFVCPath(eq(vcs), any(FilePath.class))).thenReturn(false);
        vcsHelperStatic.when(() -> VcsHelper.getTFSVcsByPath(virtualDirectory)).thenReturn(vcs);
        versionControlPathStatic.when(() -> VersionControlPath.getFilePath(anyString(), anyBoolean()))
                .thenAnswer(invocation -> new LocalFilePath(
                        invocation.<String>getArgument(0),
                        invocation.<Boolean>getArgument(1)));

        final DocumentReferenceManager documentReferenceManager = mock(DocumentReferenceManager.class);
        when(documentReferenceManager.create(virtualDirectory)).thenReturn(mock(DocumentReference.class));
        documentReferenceManagerStatic.when(DocumentReferenceManager::getInstance).thenReturn(documentReferenceManager);
        undoManagerStatic.when(() -> UndoManager.getInstance(project)).thenReturn(mock(UndoManager.class));

        when(vcs.getProject()).thenReturn(project);
        when(vcs.getDeleteConfirmation()).thenReturn(deleteConfirmation);
        when(vcs.getServerContext(anyBoolean())).thenReturn(serverContext);
        when(deleteConfirmation.getValue()).thenReturn(VcsShowConfirmationOption.Value.DO_ACTION_SILENTLY);

        when(virtualDirectory.getPath()).thenReturn(directory.toString());
        when(virtualDirectory.getName()).thenReturn("directory");
        when(virtualDirectory.isDirectory()).thenReturn(true);
        final VirtualFile parent = mock(VirtualFile.class);
        when(parent.getPath()).thenReturn(directory.getParent().toString());
        when(virtualDirectory.getParent()).thenReturn(parent);

        when(client.deleteFilesRecursively(any(), any(), anyList())).thenReturn(new TfvcDeleteResult());

        listener = new TFSFileSystemListener(project);
    }

    @Test
    public void directoryWithoutChangesIsDeletedByTfvcOnly() throws IOException {
        final Path versioned = file("versioned.txt");
        status();
        whenDeletedByTfvcRemove(versioned, directory);

        assertTrue(listener.delete(virtualDirectory));

        verify(client, never()).undoLocalChanges(any(), any(), anyList());
        verifyDeletedByTfvc(local(directory));
    }

    /** The user is asked to accept the license, but the operation can't wait for it on the UI thread. */
    @Test
    public void licenseIsNotAcceptedYet() throws IOException {
        when(client.getStatusForFiles(any(), any(), anyList())).thenReturn(null);

        final IOException error = assertThrows(IOException.class, () -> listener.rename(virtualDirectory, "renamed"));
        assertTrue(error.getMessage(), error.getMessage().contains("accept the license agreement"));
        assertFalse(listener.delete(virtualDirectory));

        verify(client, never()).renameFiles(any(), any(), any());
        verify(client, never()).deleteFilesRecursively(any(), any(), anyList());
    }

    @Test
    public void filesUnknownToTfvcAreLeftToTheIde() throws IOException {
        final Path versioned = file("versioned.txt");
        file("bin/ignored.dll");
        status();
        whenDeletedByTfvcRemove(versioned);

        // TFVC never deletes the files it ignores: when it is done, the IDE has to delete what is left.
        assertFalse(listener.delete(virtualDirectory));
        verifyDeletedByTfvc(local(directory));
    }

    @Test
    public void directoryWithAnEditedFileIsDeletedCompletely() throws IOException {
        final Path versioned = file("versioned.txt");
        final Path edited = file("edited.txt");
        status(change(edited, ServerStatusType.EDIT));
        whenDeletedByTfvcRemove(versioned, edited, directory);

        assertTrue(listener.delete(virtualDirectory));

        // TFVC refuses to delete a directory with pending changes, so they are undone first
        final InOrder order = inOrder(client);
        order.verify(client).undoLocalChanges(project, serverContext, ImmutableList.of(local(edited)));
        order.verify(client).deleteFilesRecursively(project, serverContext, ImmutableList.of(local(directory)));
    }

    @Test
    public void directoryWithANewFileIsDeletedFromTfvc() throws IOException {
        final Path versioned = file("versioned.txt");
        final Path unversioned = file("new.txt");
        status(candidate(unversioned, ServerStatusType.ADD));
        whenDeletedByTfvcRemove(versioned);

        // The IDE deletes the new file, but the versioned one has to be deleted by TFVC, or it stays on the server.
        assertFalse(listener.delete(virtualDirectory));
        verify(client, never()).undoLocalChanges(any(), any(), anyList());
        verifyDeletedByTfvc(local(directory));
    }

    @Test
    public void everyChangeInTheDirectoryIsUndone() throws IOException {
        final Path edited = file("edited.txt");
        final Path added = file("added.txt");
        final Path unversioned = file("new.txt");
        final Path scheduledForDeletion = directory.resolve("deleted.txt");
        final Path missing = directory.resolve("missing.txt");
        status(
                change(edited, ServerStatusType.EDIT),
                change(added, ServerStatusType.ADD, ServerStatusType.EDIT),
                candidate(unversioned, ServerStatusType.ADD),
                change(scheduledForDeletion, ServerStatusType.DELETE),
                candidate(missing, ServerStatusType.DELETE));

        assertFalse(listener.delete(virtualDirectory));

        verify(client).undoLocalChanges(project, serverContext, ImmutableList.of(local(edited), local(added)));
        verifyDeletedByTfvc(local(directory));
    }

    @Test
    public void fileMovedIntoTheDirectoryIsDeletedAtItsOldPlace() throws IOException {
        final Path moved = file("moved.txt");
        status(renamed(moved, "$/project/other/moved.txt"));

        assertFalse(listener.delete(virtualDirectory));

        final InOrder order = inOrder(client);
        order.verify(client).undoLocalChanges(project, serverContext, ImmutableList.of(local(moved)));
        order.verify(client).deleteFilesRecursively(
                project,
                serverContext,
                ImmutableList.of(new TfsServerPath(WORKSPACE, "$/project/other/moved.txt")));
        order.verify(client).deleteFilesRecursively(project, serverContext, ImmutableList.of(local(directory)));
    }

    @Test
    public void renamedDirectoryIsDeletedAtItsOldPlace() throws IOException {
        final Path edited = file("edited.txt");
        status(
                renamed(directory, "$/project/oldDirectory"),
                renamed(edited, "$/project/oldDirectory/edited.txt"));

        assertFalse(listener.delete(virtualDirectory));

        final InOrder order = inOrder(client);
        order.verify(client).undoLocalChanges(
                project,
                serverContext,
                ImmutableList.of(local(directory), local(edited)));
        // the file is a part of the directory: deleting it separately fails after its parent is deleted
        order.verify(client).deleteFilesRecursively(
                project,
                serverContext,
                ImmutableList.of(new TfsServerPath(WORKSPACE, "$/project/oldDirectory")));
        verify(client, never()).deleteFilesRecursively(project, serverContext, ImmutableList.of(local(directory)));
    }

    @Test
    public void directoryUnknownToTfvcIsLeftToTheIde() throws IOException {
        final Path unversioned = file("new.txt");
        status(candidate(unversioned, ServerStatusType.ADD));
        when(client.deleteFilesRecursively(any(), any(), anyList())).thenReturn(new TfvcDeleteResult(
                Collections.emptyList(),
                Collections.singletonList(local(directory)),
                Collections.emptyList()));

        assertFalse(listener.delete(virtualDirectory));
    }

    @Test
    public void errorOfTfvcStopsTheDeletion() throws IOException {
        file("versioned.txt");
        status();
        when(client.deleteFilesRecursively(any(), any(), anyList())).thenReturn(new TfvcDeleteResult(
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.singletonList("TF14060: The item cannot be deleted.")));

        final IOException error = assertThrows(IOException.class, () -> listener.delete(virtualDirectory));
        assertTrue(error.getMessage(), error.getMessage().contains("TF14060"));
    }

    @Test
    public void filesTfvcDoesNotManageAreMovedWithTheDirectory() throws IOException {
        final Path versioned = file("versioned.txt");
        final Path unversioned = file("new.txt");
        file("bin/Debug/ignored.dll");
        status(candidate(unversioned, ServerStatusType.ADD));
        whenRenamedByTfvcMove("versioned.txt");

        assertTrue(listener.rename(virtualDirectory, "renamed"));

        verify(client).renameFiles(project, serverContext, Collections.singletonMap(directory, renamed));
        assertFalse(Files.exists(versioned));
        assertFalse("Nothing should be left at the old place", Files.exists(directory));
        assertContent("versioned.txt");
        assertContent("new.txt");
        assertContent("bin/Debug/ignored.dll");
    }

    @Test
    public void remainingFilesAreMergedIntoTheRenamedDirectory() throws IOException {
        file("source/versioned.txt");
        file("source/ignored.user");
        status();
        whenRenamedByTfvcMove("source/versioned.txt");

        assertTrue(listener.rename(virtualDirectory, "renamed"));

        assertFalse(Files.exists(directory));
        assertContent("source/versioned.txt");
        assertContent("source/ignored.user");
    }

    @Test
    public void existingFilesAreNeverOverwritten() throws IOException {
        final Path left = file("versioned.txt");
        status();
        // the file is locked by another process: TFVC has copied it, but couldn't remove the old copy
        when(client.renameFiles(any(), any(), any())).thenAnswer(invocation -> {
            Files.createDirectories(renamed);
            Files.write(renamed.resolve("versioned.txt"), Collections.singletonList("the new copy"));
            return RENAMED;
        });

        assertTrue(listener.rename(virtualDirectory, "renamed"));

        assertTrue(Files.exists(left));
        assertEquals(
                Collections.singletonList("the new copy"),
                Files.readAllLines(renamed.resolve("versioned.txt")));
    }

    @Test
    public void directoryUnknownToTfvcIsRenamedByTheIde() throws IOException {
        final Path first = file("first.txt");
        final Path second = file("second.txt");
        status(candidate(first, ServerStatusType.ADD), candidate(second, ServerStatusType.ADD));
        when(client.renameFiles(any(), any(), any())).thenReturn(NOT_FOUND);

        assertFalse(listener.rename(virtualDirectory, "renamed"));

        verify(client, times(1)).renameFiles(any(), any(), any());
        assertTrue(Files.exists(first));
    }

    @Test
    public void directoryWithOneNewFileIsRenamedInTfvc() throws IOException {
        file("versioned.txt");
        final Path unversioned = file("new.txt");
        status(candidate(unversioned, ServerStatusType.ADD));
        whenRenamedByTfvcMove("versioned.txt");

        // the only change is a new file, but the directory itself is still versioned
        assertTrue(listener.rename(virtualDirectory, "renamed"));
        verify(client).renameFiles(project, serverContext, Collections.singletonMap(directory, renamed));
    }

    @Test
    public void addedFilesOfANewDirectoryKeepTheirChanges() throws IOException {
        final Path added = file("added.txt");
        final Path nestedAdded = file("nested/added.txt");
        final Path unversioned = file("new.txt");
        status(
                change(added, ServerStatusType.ADD),
                change(nestedAdded, ServerStatusType.ADD),
                candidate(unversioned, ServerStatusType.ADD));
        when(client.renameFiles(any(), any(), any())).thenAnswer(invocation -> {
            final Map<Path, Path> paths = invocation.getArgument(2);
            if (paths.containsKey(directory)) {
                return NOT_FOUND;
            }
            for (final Map.Entry<Path, Path> entry : paths.entrySet()) {
                Files.createDirectories(entry.getValue().getParent());
                Files.move(entry.getKey(), entry.getValue());
            }
            return RENAMED;
        });

        assertTrue(listener.rename(virtualDirectory, "renamed"));

        // everything goes in one request: this code blocks the UI
        verify(client).renameFiles(project, serverContext, ImmutableMap.of(
                added, renamed.resolve("added.txt"),
                nestedAdded, renamed.resolve("nested/added.txt")));
        assertFalse(Files.exists(directory));
        assertContent("added.txt");
        assertContent("nested/added.txt");
        assertContent("new.txt");
    }

    @Test
    public void directoryIsMovedWithItsRemainingFiles() throws IOException {
        file("versioned.txt");
        file("bin/ignored.dll");
        final Path parent = temporaryFolder.newFolder("parent").toPath().toRealPath();
        renamed = parent.resolve("directory");
        final VirtualFile newParent = mock(VirtualFile.class);
        when(newParent.getPath()).thenReturn(parent.toString());
        status();
        whenRenamedByTfvcMove("versioned.txt");

        assertTrue(listener.move(virtualDirectory, newParent));

        assertFalse(Files.exists(directory));
        assertContent("versioned.txt");
        assertContent("bin/ignored.dll");
    }

    @Test
    public void errorOfTfvcStopsTheRename() throws IOException {
        final Path versioned = file("versioned.txt");
        status();
        when(client.renameFiles(any(), any(), any())).thenReturn(new TfvcRenameResult(
                false,
                false,
                Collections.singletonList("TF10187: The item is locked for check-out.")));

        final IOException error = assertThrows(
                IOException.class,
                () -> listener.rename(virtualDirectory, "renamed"));

        assertTrue(error.getMessage(), error.getMessage().contains("TF10187"));
        assertTrue(Files.exists(versioned));
    }

    @Test
    public void emptyDirectoriesSurviveWhenOnlyTheCaseOfTheNameChanges() throws IOException {
        file("versioned.txt");
        Files.createDirectory(directory.resolve("empty"));
        renamed = directory.resolveSibling("DIRECTORY");
        status();
        // this is what the SDK does with the disk in this case
        when(client.renameFiles(any(), any(), any())).thenAnswer(invocation -> {
            assertTrue(directory.toFile().renameTo(renamed.toFile()));
            return RENAMED;
        });

        assertTrue(listener.rename(virtualDirectory, "DIRECTORY"));

        assertContent("versioned.txt");
        assertTrue(Files.isDirectory(renamed.resolve("empty")));
        assertEquals("DIRECTORY", renamed.toRealPath().getFileName().toString());
    }

    private void whenRenamedByTfvcMove(final String... relativePaths) {
        when(client.renameFiles(project, serverContext, Collections.singletonMap(directory, renamed))).thenAnswer(invocation -> {
            for (final String relativePath : relativePaths) {
                final Path target = renamed.resolve(relativePath);
                Files.createDirectories(target.getParent());
                Files.move(directory.resolve(relativePath), target);
            }
            return RENAMED;
        });
    }

    private void assertContent(final String relativePath) throws IOException {
        assertEquals(
                Collections.singletonList(relativePath),
                Files.readAllLines(renamed.resolve(relativePath)));
    }

    private Path file(final String relativePath) throws IOException {
        final Path file = directory.resolve(relativePath);
        Files.createDirectories(file.getParent());
        return Files.write(file, Collections.singletonList(relativePath));
    }

    private void status(final PendingChange... changes) {
        when(client.getStatusForFiles(project, serverContext, Collections.singletonList(directory.toString())))
                .thenReturn(Arrays.asList(changes));
    }

    private void whenDeletedByTfvcRemove(final Path... paths) {
        when(client.deleteFilesRecursively(any(), any(), anyList())).thenAnswer(invocation -> {
            for (final Path path : paths) {
                Files.delete(path);
            }
            return new TfvcDeleteResult(Arrays.asList(paths), Collections.emptyList(), Collections.emptyList());
        });
    }

    private void verifyDeletedByTfvc(final TfsPath... paths) {
        verify(client).deleteFilesRecursively(project, serverContext, Arrays.asList(paths));
    }

    private static TfsLocalPath local(final Path path) {
        return new TfsLocalPath(path.toString());
    }

    private static PendingChange change(final Path path, final ServerStatusType... types) {
        return change(path, false, "", types);
    }

    private static PendingChange candidate(final Path path, final ServerStatusType... types) {
        return change(path, true, "", types);
    }

    private static PendingChange renamed(final Path path, final String source) {
        return change(path, false, source, ServerStatusType.RENAME);
    }

    private static PendingChange change(
            final Path path,
            final boolean isCandidate,
            final String source,
            final ServerStatusType... types) {
        final List<ServerStatusType> changeTypes = ImmutableList.copyOf(types);
        return new PendingChange(
                "$/project/directory/" + path.getFileName(), path.toString(), "5", "owner", "date", "none",
                changeTypes, WORKSPACE, "computer", isCandidate, source);
    }
}
