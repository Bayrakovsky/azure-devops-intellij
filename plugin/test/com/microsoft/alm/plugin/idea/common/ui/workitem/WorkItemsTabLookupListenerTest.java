// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.ui.workitem;

import com.microsoft.alm.plugin.context.RepositoryContext;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.context.ServerContextManager;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.ui.common.VcsTabStatus;
import com.microsoft.alm.plugin.operations.WorkItemLookupOperation;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import javax.ws.rs.NotAuthorizedException;
import java.net.URI;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class WorkItemsTabLookupListenerTest extends IdeaAbstractTest {
    @Mock
    private VcsWorkItemsModel model;

    @Mock
    private ServerContextManager serverContextManager;

    @Mock
    private MockedStatic<ServerContextManager> serverContextManagerStatic;

    private WorkItemsTabLookupListener listener;

    @Before
    public void setUp() {
        serverContextManagerStatic.when(ServerContextManager::getInstance).thenReturn(serverContextManager);
        when(model.getTabStatus()).thenReturn(VcsTabStatus.LOADING_IN_PROGRESS); // no request is started
        listener = new WorkItemsTabLookupListener(model);
        listener.loadData(RepositoryContext.createTfvcContext("/path", "workspace", "project", URI.create("http://server/tfs/collection")),
                new WorkItemLookupOperation.WitInputs("query"));
    }

    @Test
    public void queriesAreLoadedAgainAfterSignIn() {
        when(serverContextManager.updateAuthenticationInfo(anyString())).thenReturn(mock(ServerContext.class));

        rejectPassword();
        final InOrder order = inOrder(model);
        order.verify(model).loadData();
        order.verify(model).setContextFound(false);

        listener.notifyLookupResults(mock(WorkItemLookupOperation.WitResults.class));
        listener.notifyLookupCompleted();
        order.verify(model).setContextFound(true);
    }

    @Test
    public void queriesAreNotLoadedIfSignInIsCancelled() {
        rejectPassword();

        verify(model).setTabStatus(VcsTabStatus.NO_AUTH_INFO);
        verify(model).setContextFound(false);
        verify(model, never()).setContextFound(true);
        verify(model, never()).loadData();
    }

    private void rejectPassword() {
        final WorkItemLookupOperation.WitResults results = mock(WorkItemLookupOperation.WitResults.class);
        when(results.hasError()).thenReturn(true);
        when(results.getError()).thenReturn(new NotAuthorizedException("NTLM"));
        listener.notifyLookupResults(results);
        listener.notifyLookupCompleted();
    }
}
