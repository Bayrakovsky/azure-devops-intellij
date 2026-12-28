// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

/*
 * Copyright 2000-2009 JetBrains s.r.o.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package com.microsoft.alm.plugin.idea.tfvc.core.tfs.conflicts;

import com.intellij.diff.DiffManager;
import com.intellij.diff.DiffRequestFactory;
import com.intellij.diff.InvalidDiffRequestException;
import com.intellij.diff.merge.MergeRequest;
import com.intellij.diff.merge.MergeResult;
import com.intellij.openapi.diff.DiffBundle;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.util.io.StreamUtil;
import com.intellij.openapi.vcs.VcsBundle;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.history.VcsRevisionNumber;
import com.intellij.openapi.vfs.VirtualFile;
import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.tfvc.exceptions.MergeFailedException;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ContentTriplet;

import java.io.File;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

public class DialogContentMerger implements ContentMerger {

    public boolean mergeContent(final ContentTriplet contentTriplet, final Project project, final VirtualFile localFile,
                                final VcsRevisionNumber serverVersion) throws VcsException {
        ArgumentHelper.checkIfFileWriteable(new File(localFile.getPath()));

        final Document document = FileDocumentManager.getInstance().getDocument(localFile);
        if (document == null) {
            throw new MergeFailedException(
                    TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_BINARY, localFile.getPresentableUrl()), true);
        }

        final String mergeWindowTitle = VcsBundle.message(
                "multiple.file.merge.request.title",
                FileUtil.toSystemDependentName(localFile.getPresentableUrl()));
        final String leftPanelTitle = DiffBundle.message("merge.version.title.our");
        final String centerPanelTitle = DiffBundle.message("merge.version.title.base");
        final String rightPanelTitle = serverVersion != null
                ? DiffBundle.message("merge.version.title.their.with.revision", serverVersion.asString())
                : DiffBundle.message("merge.version.title.their");
        final MergeRequest request;
        AtomicReference<MergeResult> result = new AtomicReference<>();
        try {
            request = DiffRequestFactory.getInstance().createMergeRequest(
                    project,
                    localFile.getFileType(),
                    document,
                    Arrays.asList(
                        StreamUtil.convertSeparators(contentTriplet.localContent),
                        StreamUtil.convertSeparators(contentTriplet.baseContent),
                        StreamUtil.convertSeparators(contentTriplet.serverContent)
                    ),
                    mergeWindowTitle,
                    Arrays.asList(leftPanelTitle, centerPanelTitle, rightPanelTitle), result::set);
        } catch (InvalidDiffRequestException e) {
            throw new RuntimeException(e);
        }

        DiffManager.getInstance().showMerge(project, request);

        // Without a result nothing was merged
        if (result.get() == null || result.get() == MergeResult.CANCEL) {
            return false;
        }

        // The conflict will be marked as resolved, so the merged text must not exist only in the editor
        FileDocumentManager.getInstance().saveDocument(document);
        return true;
    }
}
