// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.git.utils;

import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.context.ServerContextManager;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import git4idea.GitRemoteBranch;
import git4idea.repo.GitRemote;
import git4idea.repo.GitRepository;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class TfGitHelperTest extends IdeaAbstractTest {
    @Mock
    private GitRepository repository;

    @Mock
    private MockedStatic<ServerContextManager> serverContextManagerStatic;

    @Test
    public void isTfGitRepository() {
        assertTrue(isTfGitRepository("https://dev.azure.com/org/project/_git/repo"));
        assertTrue(isTfGitRepository("http://server:8080/tfs/collection/_git/repo"));
        assertTrue(isTfGitRepository("git@ssh.dev.azure.com:v3/org/project/repo"));
        assertTrue(isTfGitRepository("org@vs-ssh.visualstudio.com:v3/org/project/repo"));
        assertFalse(isTfGitRepository("git@github.com:org/repo.git"));
    }

    @Test
    public void getSavedServerContext_sshRemote() {
        // Contexts are kept under the web addresses of the repositories
        final ServerContextManager serverContextManager = mock(ServerContextManager.class);
        final ServerContext context = mock(ServerContext.class);
        serverContextManagerStatic.when(ServerContextManager::getInstance).thenReturn(serverContextManager);
        when(serverContextManager.get("https://dev.azure.com/org/project/_git/repo")).thenReturn(context);
        setRemoteUrl("git@ssh.dev.azure.com:v3/org/project/repo");

        assertSame(context, TfGitHelper.getSavedServerContext(repository));
    }

    @Test
    public void getDefaultBranch() {
        final GitRemoteBranch develop = createBranch("origin/develop");
        final GitRemoteBranch main = createBranch("origin/main");
        final GitRemoteBranch master = createBranch("origin/master");

        assertSame(main, getDefaultBranch(develop, main));
        assertSame(master, getDefaultBranch(develop, main, master));
        assertSame(develop, getDefaultBranch(develop));
    }

    private static GitRemoteBranch createBranch(final String name) {
        final GitRemoteBranch branch = mock(GitRemoteBranch.class);
        when(branch.getName()).thenReturn(name);
        return branch;
    }

    private static GitRemoteBranch getDefaultBranch(final GitRemoteBranch... branches) {
        return TfGitHelper.getDefaultBranch(Arrays.asList(branches), Collections.singletonList(createRemote("https://url")));
    }

    private boolean isTfGitRepository(final String url) {
        setRemoteUrl(url);
        return TfGitHelper.isTfGitRepository(repository);
    }

    private void setRemoteUrl(final String url) {
        when(repository.getRemotes()).thenReturn(Collections.singletonList(createRemote(url)));
    }

    private static GitRemote createRemote(final String url) {
        return new GitRemote("origin",
                Collections.singletonList(url), Collections.singletonList(url), Collections.emptyList(), Collections.emptyList());
    }
}
