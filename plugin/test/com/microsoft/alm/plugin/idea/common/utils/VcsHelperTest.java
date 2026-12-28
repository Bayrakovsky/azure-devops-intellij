// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.utils;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.vcs.ProjectLevelVcsManager;
import com.intellij.openapi.vfs.VirtualFile;
import com.microsoft.alm.plugin.context.RepositoryContext;
import com.microsoft.alm.plugin.context.RepositoryContextManager;
import com.microsoft.alm.plugin.external.models.Workspace;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.git.utils.TfGitHelper;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcWorkspaceLocator;
import git4idea.GitUtil;
import git4idea.GitVcs;
import git4idea.branch.GitBranchUtil;
import git4idea.repo.GitRemote;
import git4idea.repo.GitRepository;
import git4idea.repo.GitRepositoryManager;
import org.jetbrains.annotations.Nullable;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class VcsHelperTest extends IdeaAbstractTest {

    @Mock
    private ProjectLevelVcsManager mockProjectLevelVcsManager;
    @Mock
    private Project mockProject;
    @Mock
    private GitRepository mockGitRepository;

    @Mock
    private MockedStatic<ProjectLevelVcsManager> projectLevelVcsManagerStatic;

    @Mock
    private MockedStatic<TfGitHelper> tfGitHelperStatic;

    @Before
    public void setUp() {
        projectLevelVcsManagerStatic.when(() -> ProjectLevelVcsManager.getInstance(mockProject))
                .thenReturn(mockProjectLevelVcsManager);
    }

    @Test
    public void testGetTeamProjectFromTfvcServerPath() {
        Assert.assertEquals("", VcsHelper.getTeamProjectFromTfvcServerPath(null));
        Assert.assertEquals("", VcsHelper.getTeamProjectFromTfvcServerPath(""));
        Assert.assertEquals("", VcsHelper.getTeamProjectFromTfvcServerPath("$/"));
        Assert.assertEquals("", VcsHelper.getTeamProjectFromTfvcServerPath("$"));
        Assert.assertEquals("", VcsHelper.getTeamProjectFromTfvcServerPath("/"));
        Assert.assertEquals("proj", VcsHelper.getTeamProjectFromTfvcServerPath("$/proj"));
        Assert.assertEquals("proj", VcsHelper.getTeamProjectFromTfvcServerPath("$/proj/"));
        Assert.assertEquals("proj", VcsHelper.getTeamProjectFromTfvcServerPath("$/proj/one"));
        Assert.assertEquals("proj", VcsHelper.getTeamProjectFromTfvcServerPath("$/proj/one/"));
    }

    @Test
    public void testIsTfVcs_True() {
        setupVcs(false, true);
        assertTrue(VcsHelper.isTfVcs(mockProject));
    }

    @Test
    public void testIsTfVcs_False() {
        setupVcs(false, false);
        assertFalse(VcsHelper.isTfVcs(mockProject));
    }

    @Test
    public void testIsGitVcs_True() {
        setupVcs(true, false);
        assertTrue(VcsHelper.isGitVcs(mockProject));
    }

    @Test
    public void testIsGitVcs_False() {
        setupVcs(false, false);
        assertFalse(VcsHelper.isGitVcs(mockProject));
    }

    @Test
    public void testIsVstsRepo_Tfvc() {
        setupVcs(false, true);
        assertTrue(VcsHelper.isVstsRepo(mockProject));
    }

    @Test
    public void testIsVstsRepo_Neither() {
        setupVcs(false, false);
        assertFalse(VcsHelper.isVstsRepo(mockProject));
    }

    @Test
    public void testIsVstsRepo_GitNoRepoFound() {
        setupVcs(true, false);
        assertFalse(VcsHelper.isVstsRepo(mockProject));
    }

    @Test
    public void testIsVstsRepo_GitVsts() {
        setupVcs(true, false, mockGitRepository);
        assertTrue(VcsHelper.isVstsRepo(mockProject));
    }

    @Test
    public void testIsVstsRepo_NullProject() {
        assertFalse(VcsHelper.isVstsRepo(null));
    }

    @Test
    public void testGetRepositoryContext_teamProjectOfTheProjectFolder() {
        final Workspace.Mapping first = new Workspace.Mapping("$/First", "/tfs/first", false);
        final Workspace.Mapping cloaked = new Workspace.Mapping("$/First/Large", null, true);
        final Workspace.Mapping second = new Workspace.Mapping("$/Second/Main", "/tfs/second", false);

        assertEquals("Second", getTeamProject("/tfs/second/app", cloaked, first, second));
        assertEquals("First", getTeamProject("/tfs/first", cloaked, second, first));
    }

    @Test
    public void testGetRepositoryContext_wholeCollectionIsMapped() {
        final Workspace.Mapping root = new Workspace.Mapping("$/", "/tfs", false);

        assertEquals("Proj001", getTeamProject("/tfs/Proj001/app", root));
        assertEquals("", getTeamProject("/tfs", root));
    }

    @Test
    public void testGetRepositoryContext_workspaceIsLookedUpOnce() {
        setupVcs(false, true);
        when(mockProject.getBasePath()).thenReturn("/tfs/once");
        try (MockedStatic<TfvcWorkspaceLocator> locator = mockStatic(TfvcWorkspaceLocator.class)) {
            locator.when(() -> TfvcWorkspaceLocator.getPartialWorkspace(mockProject, false))
                    .thenReturn(createWorkspace(new Workspace.Mapping("$/Proj001", "/tfs/once", false)));

            final RepositoryContext context = VcsHelper.getRepositoryContext(mockProject);

            assertNotNull(context);
            assertSame(context, VcsHelper.getRepositoryContext(mockProject));
            locator.verify(() -> TfvcWorkspaceLocator.getPartialWorkspace(mockProject, false), times(1));
        }
    }

    @Test
    public void testGetRepositoryContext_currentGitBranch() {
        final List<RepositoryContext> contexts = getGitContexts("https://dev.azure.com/org/project/_git/repo", "first", "second");

        assertEquals("refs/heads/first", contexts.get(0).getBranch());
        assertEquals("refs/heads/second", contexts.get(1).getBranch());
    }

    @Test
    public void testGetRepositoryContext_sshRemote() {
        // The web address is needed to work with the server
        final RepositoryContext context = getGitContexts("git@ssh.dev.azure.com:v3/org/project/repo", "main").get(0);

        assertEquals("https://dev.azure.com/org/project/_git/repo", context.getUrl());
    }

    private List<RepositoryContext> getGitContexts(final String remoteUrl, final String... currentBranches) {
        setupVcs(true, false);
        when(mockProject.getBasePath()).thenReturn("/git/repo");
        final GitRepositoryManager manager = mock(GitRepositoryManager.class);
        final VirtualFile root = mock(VirtualFile.class);
        when(root.getName()).thenReturn("repo");
        when(mockGitRepository.getRoot()).thenReturn(root);
        when(manager.getRepositoryForRootQuick(ArgumentMatchers.<VirtualFile>any())).thenReturn(mockGitRepository);
        final GitRemote remote = mock(GitRemote.class);
        when(remote.getFirstUrl()).thenReturn(remoteUrl);
        tfGitHelperStatic.when(() -> TfGitHelper.isTfGitRepository(mockGitRepository)).thenReturn(true);
        tfGitHelperStatic.when(() -> TfGitHelper.getTfGitRemote(mockGitRepository)).thenReturn(remote);
        final List<RepositoryContext> contexts = new ArrayList<>();
        try (MockedStatic<GitUtil> gitUtil = mockStatic(GitUtil.class);
             MockedStatic<GitBranchUtil> branchUtil = mockStatic(GitBranchUtil.class);
             MockedStatic<ProjectUtil> projectUtil = mockStatic(ProjectUtil.class)) {
            gitUtil.when(() -> GitUtil.getRepositoryManager(mockProject)).thenReturn(manager);
            for (final String branch : currentBranches) {
                branchUtil.when(() -> GitBranchUtil.getDisplayableBranchText(mockGitRepository)).thenReturn(branch);
                contexts.add(VcsHelper.getRepositoryContext(mockProject));
            }
        }
        return contexts;
    }

    private String getTeamProject(final String projectFolder, final Workspace.Mapping... mappings) {
        setupVcs(false, true);
        when(mockProject.getBasePath()).thenReturn(projectFolder);
        RepositoryContextManager.getInstance().remove(projectFolder);
        try (MockedStatic<TfvcWorkspaceLocator> locator = mockStatic(TfvcWorkspaceLocator.class)) {
            locator.when(() -> TfvcWorkspaceLocator.getPartialWorkspace(mockProject, false)).thenReturn(createWorkspace(mappings));
            return VcsHelper.getRepositoryContext(mockProject).getTeamProjectName();
        }
    }

    private static Workspace createWorkspace(final Workspace.Mapping... mappings) {
        return new Workspace("http://server:8080/tfs/collection", "workspace", "", "", "", Arrays.asList(mappings));
    }

    private void setupVcs(final boolean isGit, final boolean isTfvc) {
        setupVcs(isGit, isTfvc, null);
    }

    private void setupVcs(final boolean isGit, final boolean isTfvc, @Nullable GitRepository tfGitRepository) {
        when(TfGitHelper.getTfGitRepository(mockProject)).thenReturn(tfGitRepository);
        when(mockProjectLevelVcsManager.checkVcsIsActive(GitVcs.NAME)).thenReturn(isGit);
        when(mockProjectLevelVcsManager.checkVcsIsActive(TFSVcs.TFVC_NAME)).thenReturn(isTfvc);
    }
}
