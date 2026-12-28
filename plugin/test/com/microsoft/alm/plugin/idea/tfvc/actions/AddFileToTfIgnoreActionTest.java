// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.actions;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.util.ThrowableComputable;
import com.microsoft.alm.plugin.external.exceptions.ToolException;
import com.microsoft.alm.plugin.external.exceptions.WorkspaceCouldNotBeDeterminedException;
import com.microsoft.alm.plugin.external.models.Workspace;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.services.LocalizationServiceImpl;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcWorkspaceLocator;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class AddFileToTfIgnoreActionTest extends IdeaAbstractTest {
    @Mock
    private Project project;

    @Mock
    private ProgressManager progressManager;

    @Mock
    private MockedStatic<ProgressManager> progressManagerStatic;

    @Mock
    private MockedStatic<TfvcWorkspaceLocator> workspaceLocator;

    @Mock
    private MockedStatic<Messages> messages;

    @Before
    public void setUp() throws Exception {
        // Static mocks are bound to the thread of the test, so everything has to run on it
        progressManagerStatic.when(ProgressManager::getInstance).thenReturn(progressManager);
        when(progressManager.runProcessWithProgressSynchronously(any(ThrowableComputable.class), any(), anyBoolean(), any()))
                .thenAnswer(invocation -> invocation.<ThrowableComputable<?, ?>>getArgument(0).compute());
    }

    @Test
    public void workspaceIsUnknown() {
        workspaceLocator.when(() -> TfvcWorkspaceLocator.getPartialWorkspace(eq(project), anyBoolean()))
                .thenThrow(new WorkspaceCouldNotBeDeterminedException());

        performAction("$/project/$file.txt");

        verifyError(LocalizationServiceImpl.getInstance().getExceptionMessage(
                new ToolException(ToolException.KEY_TF_WORKSPACE_COULD_NOT_BE_DETERMINED)));
    }

    @Test
    public void fileIsNotMapped() {
        final Workspace workspace = new Workspace("server", "workspace", "computer", "owner", "",
                Collections.singletonList(new Workspace.Mapping("$/project", "/workspace/project", false)));
        workspaceLocator.when(() -> TfvcWorkspaceLocator.getPartialWorkspace(eq(project), anyBoolean())).thenReturn(workspace);

        performAction("$/other/$file.txt");

        verifyError(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_ACTION_ADD_TO_TFIGNORE_NOT_MAPPED, "$/other/$file.txt"));
    }

    private void performAction(final String serverPath) {
        new AddFileToTfIgnoreAction(project, serverPath).actionPerformed(mock(AnActionEvent.class));
    }

    private void verifyError(final String message) {
        messages.verify(() -> Messages.showErrorDialog(eq(project), eq(message), anyString()));
    }
}
