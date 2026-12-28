// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.google.common.collect.ImmutableList;
import com.intellij.openapi.components.ServiceManager;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.changes.Change;
import com.intellij.openapi.vcs.changes.ContentRevision;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vcs.changes.CommitContext;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.utils.CommandUtils;
import com.microsoft.alm.plugin.idea.MockedIdeaApplicationTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.net.URI;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class TFSCheckinEnvironmentTest extends MockedIdeaApplicationTest {
    TFSCheckinEnvironment tfsCheckinEnvironment;
    List<String> filePaths = ImmutableList.of("/path/to/file1", "/path/to/file2");
    String comment = "Committing my work";
    List<Change> changes;

    @Mock
    TFSVcs mockTFSVcs;

    @Mock
    Project mockProject;

    @Mock
    ProgressManager mockProgressManager;

    @Mock
    ServerContext mockServerContext;

    @Mock
    CommitContext mockCommitContext;

    @Mock
    private MockedStatic<CommandUtils> commandUtilsStatic;

    @Mock
    private MockedStatic<ProgressManager> progressManagerStatic;

    @Mock
    private MockedStatic<ServiceManager> serviceManagerStatic;

    @Mock
    private MockedStatic<TfsFileUtil> tfsFileUtilStatic;

    @Mock
    private MockedStatic<TfvcClient> tfvcClientStatic;

    @Mock
    private MockedStatic<VersionControlPath> versionControlPathStatic;

    @Before
    public void setUp() {
        when(mockServerContext.getUri()).thenReturn(URI.create("http://organization.visualstudio.com"));
        when(mockTFSVcs.getServerContext(anyBoolean())).thenReturn(mockServerContext);
        progressManagerStatic.when(ProgressManager::getInstance).thenReturn(mockProgressManager);
        tfvcClientStatic.when(TfvcClient::getInstance).thenReturn(new ClassicTfvcClient());
        when(mockTFSVcs.getProject()).thenReturn(mockProject);
        tfsCheckinEnvironment = new TFSCheckinEnvironment(mockTFSVcs);
    }

    @Test
    public void testCommit_Happy() {
        setupCommit();
        when(CommandUtils.checkinFiles(mockServerContext, ImmutableList.of("/path/to/file1", "/path/to/file2", "/path/to/file3"),
                comment, null)).thenReturn("12345");

        List<VcsException> exceptions =
                tfsCheckinEnvironment.commit(changes, comment, mockCommitContext, new HashSet<>());
        assertTrue(exceptions.isEmpty());
    }

    @Test
    public void testCommit_Exception() {
        setupCommit();
        when(CommandUtils.checkinFiles(any(ServerContext.class), any(List.class), any(String.class), any(List.class))).
                thenThrow(new RuntimeException("test exception"));

        List<VcsException> exceptions =
                tfsCheckinEnvironment.commit(changes, comment, mockCommitContext, new HashSet<>());
        assertEquals(1, exceptions.size());
    }

    private List<String> toCanonicalPaths(List<String> paths) {
        return paths.stream().map(FileUtil::toCanonicalPath).collect(Collectors.toList());
    }

    private void mockAddFiles(List<String> pathsToReturn) {
        when(CommandUtils.addFiles(eq(mockServerContext), anyList())).then(invocation -> {
            List<String> filesToAddPaths = invocation.getArgument(1, List.class);
            if (toCanonicalPaths(filesToAddPaths).equals(toCanonicalPaths(filePaths)))
                return pathsToReturn;
            return Collections.EMPTY_LIST;
        });
    }

    @Test
    public void testScheduleUnversionedFilesForAddition_Happy() {
        List<VirtualFile> mockFiles = setupAdd();
        mockAddFiles(filePaths);

        List<VcsException> exceptions =
                tfsCheckinEnvironment.scheduleUnversionedFilesForAddition(mockFiles);
                tfsFileUtilStatic.verify(() -> TfsFileUtil.markFileDirty(any(Project.class), eq(mockFiles.get(0))), times(1));
                tfsFileUtilStatic.verify(() -> TfsFileUtil.markFileDirty(any(Project.class), eq(mockFiles.get(1))), times(1));
        assertTrue(exceptions.isEmpty());
    }

    @Test
    public void testScheduleUnversionedFilesForAddition_FailedAdd() {
        List<VirtualFile> mockFiles = setupAdd();
        mockAddFiles(ImmutableList.of(filePaths.get(0)));

        List<VcsException> exceptions =
                tfsCheckinEnvironment.scheduleUnversionedFilesForAddition(mockFiles);
                tfsFileUtilStatic.verify(() -> TfsFileUtil.markFileDirty(any(Project.class), eq(mockFiles.get(0))), times(1));
        assertEquals(1, exceptions.size());
        assertEquals(
                TfPluginBundle.message(TfPluginBundle.KEY_TFVC_ADD_ERROR, filePaths.get(1)).replace('\\', '/'),
                exceptions.get(0).getMessage().replace('\\', '/'));
    }

    /** The directory of a new file is added together with it. */
    @Test
    public void addedDirectoryIsNotAnError() {
        List<VirtualFile> files = setupAdd();
        mockAddFiles(ImmutableList.of("/path/to", filePaths.get(0), filePaths.get(1)));

        assertEquals(Collections.emptyList(), tfsCheckinEnvironment.scheduleUnversionedFilesForAddition(files));
    }

    /** The other files may be added, so the status of all of them has to be refreshed. */
    @Test
    public void reasonOfFailedAdditionIsShown() {
        List<VirtualFile> files = setupAdd();
        when(CommandUtils.addFiles(eq(mockServerContext), anyList()))
                .thenThrow(new RuntimeException("The item $/path/to/file1 already exists."));

        List<VcsException> exceptions = tfsCheckinEnvironment.scheduleUnversionedFilesForAddition(files);

        assertEquals(1, exceptions.size());
        assertEquals("The item $/path/to/file1 already exists.", exceptions.get(0).getMessage());
        for (VirtualFile file : files) {
            tfsFileUtilStatic.verify(() -> TfsFileUtil.markFileDirty(mockProject, file));
        }
    }

    private void setupCommit() {
        Change change1 = mock(Change.class);
        Change change2 = mock(Change.class);
        Change change3 = mock(Change.class);
        ContentRevision contentRevision1 = mock(ContentRevision.class);
        ContentRevision contentRevision2 = mock(ContentRevision.class);
        ContentRevision contentRevision3 = mock(ContentRevision.class);
        changes = ImmutableList.of(change1, change2, change3);

        FilePath filePath1 = mock(FilePath.class);
        when(filePath1.getPath()).thenReturn("/path/to/file1");
        when(contentRevision1.getFile()).thenReturn(filePath1);

        FilePath filePath2 = mock(FilePath.class);
        when(filePath2.getPath()).thenReturn("/path/to/file2");
        when(contentRevision2.getFile()).thenReturn(filePath2);

        FilePath filePath3 = mock(FilePath.class);
        when(filePath3.getPath()).thenReturn("/path/to/file3");
        when(contentRevision3.getFile()).thenReturn(filePath3);

        when(change1.getBeforeRevision()).thenReturn(contentRevision1);
        when(change2.getBeforeRevision()).thenReturn(null);
        when(change3.getBeforeRevision()).thenReturn(null);
        when(change1.getAfterRevision()).thenReturn(null);
        when(change2.getAfterRevision()).thenReturn(contentRevision2);
        when(change3.getAfterRevision()).thenReturn(contentRevision3);
    }

    private List<VirtualFile> setupAdd() {
        VirtualFile mockVirtualFile1 = mock(VirtualFile.class);
        VirtualFile mockVirtualFile2 = mock(VirtualFile.class);
        when(mockVirtualFile1.getPath()).thenReturn(filePaths.get(0));
        when(mockVirtualFile2.getPath()).thenReturn(filePaths.get(1));
        when(mockVirtualFile1.isValid()).thenReturn(true);
        when(mockVirtualFile2.isValid()).thenReturn(true);

        when(VersionControlPath.getVirtualFile(any())).then(invocation -> {
            String localPath = invocation.getArgument(0, String.class);
            String canonicalPath = FileUtil.toCanonicalPath(localPath);
            if (canonicalPath.equals(FileUtil.toCanonicalPath(filePaths.get(0))))
                return mockVirtualFile1;
            else if (canonicalPath.equals(FileUtil.toCanonicalPath(filePaths.get(1))))
                return mockVirtualFile2;
            else
                return null;
        });

        return ImmutableList.of(mockVirtualFile1, mockVirtualFile2);
    }
}