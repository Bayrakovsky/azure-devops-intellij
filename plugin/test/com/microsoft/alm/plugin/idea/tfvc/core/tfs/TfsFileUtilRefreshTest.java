// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core.tfs;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.changes.VcsDirtyScopeManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import java.io.File;
import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.Silent.class)
public class TfsFileUtilRefreshTest extends IdeaAbstractTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Mock
    private Project project;

    @Mock
    private VcsDirtyScopeManager dirtyScopeManager;

    private File root;

    @Before
    public void setUp() throws IOException {
        when(project.getService(VcsDirtyScopeManager.class)).thenReturn(dirtyScopeManager);
        root = folder.getRoot().getCanonicalFile();
    }

    @Test
    public void directoriesUnknownToTheIdeAreFound() throws IOException {
        File branch = new File(root, "branch");
        assertEquals(true, branch.mkdir());

        TfsFileUtil.refreshAndInvalidate(
                project,
                new FilePath[]{getPath(new File(root, "missing"), true), getPath(branch, true)},
                false);

        ArgumentCaptor<VirtualFile> directory = ArgumentCaptor.forClass(VirtualFile.class);
        verify(dirtyScopeManager).dirDirtyRecursively(directory.capture());
        assertEquals("branch", directory.getValue().getName());
        verifyNoMoreInteractions(dirtyScopeManager);
    }

    @Test
    public void contentChangedByTheToolIsLoaded() throws IOException {
        File file = new File(root, "file.txt");
        FileUtil.writeToFile(file, "old");
        VirtualFile virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(file);
        assertNotNull(virtualFile);
        assertEquals("old", VfsUtilCore.loadText(virtualFile));

        FileUtil.writeToFile(file, "merged content");
        TfsFileUtil.refreshAndFindFile(getPath(file, false));

        assertEquals("merged content".length(), virtualFile.getLength());
        assertEquals("merged content", VfsUtilCore.loadText(virtualFile));
    }

    private static FilePath getPath(File file, boolean isDirectory) {
        return VersionControlPath.getFilePath(file.getPath(), isDirectory);
    }
}
