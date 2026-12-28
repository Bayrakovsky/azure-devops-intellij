// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.actions;

import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.microsoft.alm.plugin.external.utils.TfvcCheckoutResultUtils;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcClient;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import com.microsoft.tfs.model.connector.TfvcCheckoutResult;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;

public class CheckoutAction extends SimpleMultipleItemAction {

    public CheckoutAction() {
        super(
                TfPluginBundle.message(TfPluginBundle.KEY_ACTIONS_TFVC_CHECKOUT_TITLE),
                TfPluginBundle.message(TfPluginBundle.KEY_ACTIONS_TFVC_CHECKOUT_DESCRIPTION));
    }

    @Override
    protected void execute(@NotNull MultipleItemActionContext actionContext) {
        // Errors are shown by the super class
        runWithProgress(
                actionContext,
                () -> checkoutForEdit(actionContext),
                TfPluginBundle.message(TfPluginBundle.KEY_ACTIONS_TFVC_CHECKOUT_PROGRESS));
    }

    private static void checkoutForEdit(MultipleItemAction<?>.MultipleItemActionContext actionContext) {
        List<Path> filePaths = actionContext.itemInfos.stream()
                .map(item -> Paths.get(item.getLocalItem()))
                .collect(Collectors.toList());
        TfvcCheckoutResult checkoutResult = TfvcClient.getInstance().checkoutForEdit(
                actionContext.project,
                actionContext.serverContext,
                filePaths,
                true);

        // The files of a server workspace have become writable, and there are new pending changes
        FilePath[] refreshPaths = actionContext.itemInfos.stream()
                .map(item -> VersionControlPath.getFilePath(item.getLocalItem(), item.isFolder()))
                .toArray(FilePath[]::new);
        TfsFileUtil.refreshAndInvalidate(actionContext.project, refreshPaths, true);

        try {
            TfvcCheckoutResultUtils.verify(checkoutResult);
        } catch (VcsException e) {
            actionContext.errors.add(e);
        }
    }
}
