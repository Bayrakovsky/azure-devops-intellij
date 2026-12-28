// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.actions;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.util.ThrowableComputable;
import com.intellij.openapi.vcs.changes.VcsDirtyScopeManager;
import com.microsoft.alm.plugin.external.exceptions.WorkspaceCouldNotBeDeterminedException;
import com.microsoft.alm.plugin.external.models.Workspace;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.services.LocalizationServiceImpl;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcWorkspaceLocator;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfIgnoreUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;

public class AddFileToTfIgnoreAction extends AnAction {
    private static final Logger ourLogger = Logger.getInstance(AddFileToTfIgnoreAction.class);

    @NotNull
    private final Project myProject;

    @NotNull
    private final String myServerFilePath;

    public AddFileToTfIgnoreAction(@NotNull Project project, @NotNull String serverFilePath) {
        super(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_ACTION_ADD_TO_TFIGNORE));
        myProject = project;
        myServerFilePath = serverFilePath;
    }

    @Override
    public void actionPerformed(AnActionEvent e) {
        ourLogger.info("Performing AddFileToTfIgnoreAction for " + myServerFilePath);

        try {
            // Asks the TFVC client and maybe the server, so it must not be done on the UI thread
            Workspace partialWorkspace = ProgressManager.getInstance().runProcessWithProgressSynchronously(
                    (ThrowableComputable<Workspace, RuntimeException>) () ->
                            TfvcWorkspaceLocator.getPartialWorkspace(myProject, true),
                    TfPluginBundle.message(TfPluginBundle.KEY_TFVC_MANAGE_WORKSPACES_LOAD_MSG),
                    false,
                    myProject);
            if (partialWorkspace == null) {
                throw new WorkspaceCouldNotBeDeterminedException();
            }

            String filePath = TfsFileUtil.translateServerItemToLocalItem(partialWorkspace.getMappings(), myServerFilePath, false);
            File localFile = filePath == null ? null : new File(filePath);
            ourLogger.info("Local file path: " + localFile);

            File tfIgnore = localFile == null
                    ? null
                    : TfIgnoreUtil.findNearestOrRootTfIgnore(partialWorkspace.getMappings(), localFile);
            ourLogger.info(".tfignore location: " + tfIgnore);
            if (tfIgnore == null) {
                showError(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_ACTION_ADD_TO_TFIGNORE_NOT_MAPPED, myServerFilePath));
                return;
            }

            WriteCommandAction.writeCommandAction(myProject)
                    .run(() -> TfIgnoreUtil.addToTfIgnore(this, tfIgnore, localFile));
        } catch (RuntimeException | IOException ex) {
            ourLogger.warn("Unable to add " + myServerFilePath + " to .tfignore", ex);
            showError(LocalizationServiceImpl.getInstance().getExceptionMessage(ex));
            return;
        }

        // Usually the TFVC is already in a bad state (i.e. all the changed files are lost) before this action gets
        // called, so we need to refresh the VCS changes afterwards.
        FileDocumentManager.getInstance().saveAllDocuments();
        VcsDirtyScopeManager.getInstance(myProject).markEverythingDirty();
    }

    private void showError(String message) {
        Messages.showErrorDialog(myProject, message, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_ACTION_ADD_TO_TFIGNORE));
    }
}
