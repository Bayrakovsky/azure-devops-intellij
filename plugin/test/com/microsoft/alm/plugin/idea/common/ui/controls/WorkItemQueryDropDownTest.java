// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.ui.controls;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.Separator;
import com.intellij.openapi.project.Project;
import com.microsoft.alm.plugin.context.RepositoryContext;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.context.ServerContextManager;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.utils.IdeaHelper;
import com.microsoft.alm.plugin.idea.common.utils.VcsHelper;
import com.microsoft.alm.plugin.operations.Operation;
import com.microsoft.alm.plugin.operations.WorkItemQueriesLookupOperation;
import com.microsoft.alm.workitemtracking.webapi.models.QueryHierarchyItem;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import javax.ws.rs.NotAuthorizedException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class WorkItemQueryDropDownTest extends IdeaAbstractTest {
    private static final int MANY_REQUESTS = 10;

    @Mock
    private Project project;

    @Mock
    private ServerContextManager serverContextManager;

    @Mock
    private MockedStatic<ServerContextManager> serverContextManagerStatic;

    @Mock
    private MockedStatic<VcsHelper> vcsHelper;

    @Mock
    private MockedStatic<IdeaHelper> ideaHelper;

    private final AtomicInteger requests = new AtomicInteger();

    @Before
    public void setUp() {
        serverContextManagerStatic.when(ServerContextManager::getInstance).thenReturn(serverContextManager);
        ideaHelper.when(() -> IdeaHelper.runOnUIThread(any(Runnable.class))).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        });
        // The manager still has the context with the password that was rejected by the server
        lenient().when(serverContextManager.createContextFromGitRemoteUrl(anyString(), anyBoolean()))
                .thenReturn(mock(ServerContext.class));
    }

    @Test
    public void rejectedPasswordIsNotSentAgain_Git() {
        refreshWithRejectedPassword(RepositoryContext.createGitContext(
                "/path", "repository", "master", URI.create("https://server/tfs/collection/_git/repository")));

        assertEquals(1, requests.get());
    }

    @Test
    public void rejectedPasswordIsNotSentAgain_Tfvc() {
        refreshWithRejectedPassword(RepositoryContext.createTfvcContext(
                "/path", "workspace", "project", URI.create("https://server/tfs/collection")));

        assertEquals(1, requests.get());
    }

    @Test
    public void queriesAreLoadedByTheNextRefresh() {
        vcsHelper.when(() -> VcsHelper.getRepositoryContext(project)).thenReturn(RepositoryContext.createGitContext(
                "/path", "repository", "master", URI.create("https://server/tfs/collection/_git/repository")));
        final WorkItemQueryDropDown dropDown = new WorkItemQueryDropDown(project);
        try (MockedConstruction<WorkItemQueriesLookupOperation> ignored = rejectPassword()) {
            dropDown.refreshDropDown(true);
            dropDown.refreshDropDown(true);
        }

        assertEquals(2, requests.get());
    }

    /**
     * A folder has no query: selecting it failed with an IDE error.
     */
    @Test
    public void foldersAreNotShownAsQueries() {
        vcsHelper.when(() -> VcsHelper.getRepositoryContext(project)).thenReturn(RepositoryContext.createGitContext(
                "/path", "repository", "master", URI.create("https://server/tfs/collection/_git/repository")));
        final QueryHierarchyItem folder = new QueryHierarchyItem();
        folder.setName("Folder");
        folder.setFolder(true);
        final QueryHierarchyItem query = new QueryHierarchyItem();
        query.setName("Query");
        query.setWiql("SELECT [System.Id] FROM WorkItems");
        final WorkItemQueriesLookupOperation.QueryResults results = mock(WorkItemQueriesLookupOperation.QueryResults.class);
        when(results.getQueries()).thenReturn(Arrays.asList(folder, query));

        final WorkItemQueryDropDown dropDown = new WorkItemQueryDropDown(project);
        try (MockedConstruction<WorkItemQueriesLookupOperation> ignored = answer(results)) {
            dropDown.refreshDropDown(true);
        }

        final List<String> names = new ArrayList<>();
        for (final AnAction action : dropDown.group.getChildActionsOrStubs()) {
            if (!(action instanceof Separator)) {
                names.add(action.getTemplateText());
            }
        }
        assertEquals(Arrays.asList(TfPluginBundle.message(TfPluginBundle.KEY_VCS_WIT_QUERY_DEFAULT_QUERY), "Query"), names);
    }

    private void refreshWithRejectedPassword(final RepositoryContext repositoryContext) {
        vcsHelper.when(() -> VcsHelper.getRepositoryContext(project)).thenReturn(repositoryContext);
        final WorkItemQueryDropDown dropDown = new WorkItemQueryDropDown(project);
        try (MockedConstruction<WorkItemQueriesLookupOperation> ignored = rejectPassword()) {
            dropDown.refreshDropDown(true);
        }
    }

    private MockedConstruction<WorkItemQueriesLookupOperation> rejectPassword() {
        final WorkItemQueriesLookupOperation.QueryResults results = mock(WorkItemQueriesLookupOperation.QueryResults.class);
        lenient().when(results.hasError()).thenReturn(true);
        lenient().when(results.getError()).thenReturn(new NotAuthorizedException("NTLM"));
        lenient().when(results.getQueries()).thenReturn(Collections.emptyList());
        return answer(results);
    }

    private MockedConstruction<WorkItemQueriesLookupOperation> answer(final WorkItemQueriesLookupOperation.QueryResults results) {
        return Mockito.mockConstruction(WorkItemQueriesLookupOperation.class, (operation, context) -> {
            final ArgumentCaptor<Operation.Listener> listener = ArgumentCaptor.forClass(Operation.Listener.class);
            doNothing().when(operation).addListener(listener.capture());
            doAnswer(invocation -> {
                if (requests.incrementAndGet() < MANY_REQUESTS) {
                    listener.getValue().notifyLookupStarted();
                    listener.getValue().notifyLookupResults(results);
                    listener.getValue().notifyLookupCompleted();
                }
                return null;
            }).when(operation).doWorkAsync(any());
        });
    }
}
