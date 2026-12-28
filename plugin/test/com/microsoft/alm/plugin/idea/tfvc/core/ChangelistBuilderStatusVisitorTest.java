// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.changes.Change;
import com.intellij.openapi.vcs.changes.ChangelistBuilder;
import com.intellij.openapi.vcs.changes.ContentRevision;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.external.models.Workspace;
import com.microsoft.alm.plugin.external.utils.CommandUtils;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.core.revision.TFSContentRevision;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.StatusProvider;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@RunWith(MockitoJUnitRunner.Silent.class)
public class ChangelistBuilderStatusVisitorTest extends IdeaAbstractTest {
    private static final int VERSION = 5;
    private static final String DATE = "2026-12-24T19:01:48.000+0300";

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Mock
    private Project project;

    @Mock
    private ChangelistBuilder builder;

    @Mock
    private MockedStatic<CommandUtils> commandUtilsStatic;

    @Mock
    private MockedStatic<TfvcWorkspaceLocator> workspaceLocatorStatic;

    @Mock(answer = Answers.CALLS_REAL_METHODS)
    private MockedStatic<TFSVcs> vcsStatic;

    private Path root;
    private ChangelistBuilderStatusVisitor visitor;

    @Before
    public void setUp() throws IOException {
        root = temporaryFolder.getRoot().toPath().toRealPath();
        TFSVcs vcs = mock(TFSVcs.class);
        vcsStatic.when(() -> TFSVcs.getInstance(project)).thenReturn(vcs);

        Workspace workspace = new Workspace("server", "workspace", "computer", "owner", "comment", Arrays.asList(
                new Workspace.Mapping("$/project/archive", "", true),
                new Workspace.Mapping("$/project", root.toString(), false)));
        workspaceLocatorStatic.when(() -> TfvcWorkspaceLocator.getPartialWorkspace(eq(project), anyBoolean()))
                .thenReturn(workspace);

        visitor = new ChangelistBuilderStatusVisitor(project, builder);
    }

    /** A versioned file deleted outside of the IDE: TFVC reports it as a candidate for deletion. */
    @Test
    public void missingFileIsLocallyDeleted() {
        Path file = root.resolve("missing.txt");

        visit(candidate(file, "delete", "$/project/missing.txt"));

        verify(builder).processLocallyDeletedFile(filePath(file));
        verify(builder, never()).processUnversionedFile(any(FilePath.class));
    }

    /** The file system watcher may be late, so the IDE doesn't always know about a file that exists on the disk. */
    @Test
    public void existingFileIsUnversionedEvenIfTheIdeHasNotSeenItYet() throws IOException {
        VirtualFile directory = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(root);
        assertEquals(0, directory.getChildren().length); // the IDE has read the directory before the file was created
        Path file = Files.createFile(root.resolve("new.txt"));
        assertNull(filePath(file).getVirtualFile());

        visit(candidate(file, "add", null));

        verify(builder).processUnversionedFile(filePath(file));
        verify(builder, never()).processLocallyDeletedFile(any(FilePath.class));
    }

    @Test
    public void renamedFileIsComparedWithItsOldPath() throws IOException {
        Path file = Files.createFile(root.resolve("new.txt"));

        visit(change(file, "rename", "$/project/new.txt", "$/project/old.txt"));

        Change change = getChange();
        assertBase(change, root.resolve("old.txt"), "$/project/old.txt");
        assertEquals(filePath(file), change.getAfterRevision().getFile());
    }

    @Test
    public void renamedAndEditedFileIsComparedWithItsOldPath() throws IOException {
        Files.createDirectory(root.resolve("target"));
        Path file = Files.createFile(root.resolve("target/file.txt"));

        visit(change(file, "rename, edit", "$/project/target/file.txt", "$/project/source/file.txt"));

        assertBase(getChange(), root.resolve("source/file.txt"), "$/project/source/file.txt");
    }

    /** Each run of tf takes about half a second, and the status is refreshed all the time. */
    @Test
    public void renamedFilesDoNotNeedMoreCommands() throws IOException {
        for (int i = 0; i < 3; i++) {
            Path file = Files.createFile(root.resolve("new" + i + ".txt"));
            visit(change(file, "rename", "$/project/new" + i + ".txt", "$/project/old" + i + ".txt"));
        }

        verify(builder, times(3)).processChange(any(Change.class), any());
        commandUtilsStatic.verifyNoInteractions();
        workspaceLocatorStatic.verify(
                () -> TfvcWorkspaceLocator.getPartialWorkspace(eq(project), anyBoolean()), times(1));
    }

    /** There's no local path for the old place of the file, but its content is still available on the server. */
    @Test
    public void fileMovedFromNotMappedFolderIsComparedWithItsOldContent() throws IOException {
        Path file = Files.createFile(root.resolve("file.txt"));

        visit(change(file, "rename", "$/project/file.txt", "$/other/file.txt"));
        assertBase(getChange(), file, "$/other/file.txt");
    }

    @Test
    public void fileMovedFromCloakedFolderIsComparedWithItsOldContent() throws IOException {
        Path file = Files.createFile(root.resolve("file.txt"));

        visit(change(file, "rename", "$/project/file.txt", "$/project/archive/file.txt"));
        assertBase(getChange(), file, "$/project/archive/file.txt");
    }

    /**
     * Only the directory itself has a rename among its changes, the file has just an edit. But at the version it's
     * based on the file is located in the old directory.
     */
    @Test
    public void fileEditedInRenamedDirectoryIsComparedWithItsOldContent() throws IOException {
        Files.createDirectory(root.resolve("newDirectory"));
        Path file = Files.createFile(root.resolve("newDirectory/file.txt"));

        visit(change(file, "edit", "$/project/newDirectory/file.txt", "$/project/oldDirectory/file.txt"));

        Change change = getChange();
        assertBase(change, file, "$/project/oldDirectory/file.txt");
        assertEquals(Change.Type.MODIFICATION, change.getType());
    }

    @Test
    public void editedFileIsComparedWithItsBaseVersion() throws IOException {
        Path file = Files.createFile(root.resolve("file.txt"));

        visit(change(file, "edit", "$/project/file.txt", "$/project/file.txt"));

        Change change = getChange();
        assertEquals(TFSContentRevision.create(project, filePath(file), VERSION, DATE), change.getBeforeRevision());
        assertEquals(Change.Type.MODIFICATION, change.getType());
    }

    /** The source of a branch is another item, and there is no previous version of the new one. */
    @Test
    public void editedBranchIsAnAddition() throws IOException {
        Path file = Files.createFile(root.resolve("copy.txt"));

        visit(change(file, "merge, branch, edit", "$/project/copy.txt", "$/main/copy.txt"));

        assertEquals(Change.Type.NEW, getChange().getType());
    }

    @Test
    public void deletedFileKeepsItsBaseVersion() {
        Path file = root.resolve("deleted.txt");

        visit(change(file, "delete", "$/project/deleted.txt", "$/project/deleted.txt"));

        Change change = getChange();
        assertEquals(TFSContentRevision.create(project, filePath(file), VERSION, DATE), change.getBeforeRevision());
        assertNull(change.getAfterRevision());
    }

    /** The changed file was removed outside of the IDE. */
    @Test
    public void missingChangedFileIsLocallyDeleted() {
        Path file = root.resolve("missing.txt");

        visit(change(file, "edit", "$/project/missing.txt", "$/project/missing.txt"));

        verify(builder).processLocallyDeletedFile(filePath(file));
    }

    private void visit(PendingChange change) {
        StatusProvider.visitByStatus(visitor, change);
    }

    private Change getChange() {
        ArgumentCaptor<Change> captor = ArgumentCaptor.forClass(Change.class);
        verify(builder).processChange(captor.capture(), any());
        return captor.getValue();
    }

    private void assertBase(Change change, Path localPath, String serverPath) {
        ContentRevision base = change.getBeforeRevision();
        assertNotNull(base);
        assertEquals(filePath(localPath), base.getFile());
        assertEquals(
                TFSContentRevision.createRenameRevision(project, filePath(localPath), VERSION, DATE, serverPath),
                base);
    }

    private static FilePath filePath(Path path) {
        return VersionControlPath.getFilePath(path.toString(), Files.isDirectory(path));
    }

    private static PendingChange candidate(Path file, String changeType, String sourceItem) {
        return new PendingChange("$/project/" + file.getFileName(), file.toString(), "0", "owner", DATE, "none",
                changeType, "workspace", "computer", true, sourceItem);
    }

    private static PendingChange change(Path file, String changeType, String serverItem, String sourceItem) {
        return new PendingChange(serverItem, file.toString(), Integer.toString(VERSION), "owner", DATE, "none",
                changeType, "workspace", "computer", false, sourceItem);
    }
}
