// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.microsoft.alm.plugin.context.RepositoryContext;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.context.ServerContextManager;
import com.microsoft.alm.plugin.external.exceptions.WorkspaceCouldNotBeDeterminedException;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.utils.VcsHelper;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import javax.ws.rs.NotAuthorizedException;
import java.net.URI;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class TFSVcsTest extends IdeaAbstractTest {
    private static final URI COLLECTION = URI.create("http://server:8080/tfs/collection");

    @Mock
    private MockedStatic<VcsHelper> vcsHelper;

    @Mock
    private MockedStatic<ServerContextManager> serverContextManagerStatic;

    @Mock
    private ServerContextManager serverContextManager;

    @Mock
    private ServerContext serverContext;

    @Mock
    private TFSVcs vcs;

    @Before
    public void setUp() {
        when(vcs.getServerContext(anyBoolean())).thenCallRealMethod();
        serverContextManagerStatic.when(ServerContextManager::getInstance).thenReturn(serverContextManager);
    }

    @Test
    public void getServerContext() {
        setRepositoryContext(RepositoryContext.createTfvcContext("/tfs/app", "workspace", "Proj", COLLECTION));
        when(serverContextManager.createContextFromTfvcServerUrl(COLLECTION, "Proj", true)).thenReturn(serverContext);

        assertSame(serverContext, vcs.getServerContext(true));
    }

    @Test
    public void getServerContext_theWholeCollectionIsMapped() {
        setRepositoryContext(RepositoryContext.createTfvcContext("/tfs", "workspace", "", COLLECTION));
        when(serverContextManager.createContextFromTfvcServerUrl(COLLECTION, "", true)).thenReturn(serverContext);

        assertSame(serverContext, vcs.getServerContext(true));
    }

    @Test
    public void getServerContext_unknownWorkspace() {
        setRepositoryContext(null);

        assertThrows(WorkspaceCouldNotBeDeterminedException.class, () -> vcs.getServerContext(true));
        assertNull(vcs.getServerContext(false));
        Mockito.verifyNoInteractions(serverContextManager);
    }

    @Test
    public void getServerContext_signInCancelled() {
        setRepositoryContext(RepositoryContext.createTfvcContext("/tfs/app", "workspace", "Proj", COLLECTION));

        final NotAuthorizedException error = assertThrows(NotAuthorizedException.class, () -> vcs.getServerContext(true));
        assertEquals(TfPluginBundle.message(TfPluginBundle.KEY_WORKSPACE_DIALOG_ERRORS_AUTH_FAILED, COLLECTION),
                error.getMessage());
        assertNull(vcs.getServerContext(false));
    }

    private void setRepositoryContext(final RepositoryContext context) {
        vcsHelper.when(() -> VcsHelper.getRepositoryContext(any())).thenReturn(context);
    }
}
