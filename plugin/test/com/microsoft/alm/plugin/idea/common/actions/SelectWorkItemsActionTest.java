// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.Presentation;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vcs.VcsDataKeys;
import com.intellij.openapi.vcs.ui.CommitMessage;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.utils.VcsHelper;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class SelectWorkItemsActionTest extends IdeaAbstractTest {
    @Mock
    private Project project;

    @Mock
    private AnActionEvent event;

    @Mock
    private MockedStatic<VcsHelper> vcsHelper;

    @Mock
    private MockedStatic<Messages> messages;

    private final Presentation presentation = new Presentation();

    @Before
    public void setUp() {
        lenient().when(event.getPresentation()).thenReturn(presentation);
        final CommitMessage commitMessage = mock(CommitMessage.class);
        when(event.getDataContext()).thenReturn(dataId -> {
            if (CommonDataKeys.PROJECT.is(dataId)) {
                return project;
            }
            return VcsDataKeys.COMMIT_MESSAGE_CONTROL.is(dataId) ? commitMessage : null;
        });
    }

    /** The action is updated on the UI thread all the time, so it must not ask the client process or the server. */
    @Test
    public void updateDoesNotLookForTheWorkspace() {
        for (final boolean isAzureDevOps : new boolean[]{true, false}) {
            vcsHelper.when(() -> VcsHelper.isVstsRepo(project)).thenReturn(isAzureDevOps);

            new SelectWorkItemsAction().update(event);

            assertEquals(isAzureDevOps, presentation.isEnabled());
        }
        vcsHelper.verify(() -> VcsHelper.getRepositoryContext(any()), never());
    }

    @Test
    public void unknownWorkspaceIsReported() {
        new SelectWorkItemsAction().actionPerformed(event);

        messages.verify(() -> Messages.showErrorDialog(eq(project),
                eq(TfPluginBundle.message(TfPluginBundle.KEY_WORKSPACE_DIALOG_ERRORS_CONTEXT_FAILED)), anyString()));
    }
}
