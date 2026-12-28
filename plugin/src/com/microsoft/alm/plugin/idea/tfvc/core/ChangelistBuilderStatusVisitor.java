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

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.changes.Change;
import com.intellij.openapi.vcs.changes.ChangelistBuilder;
import com.intellij.openapi.vcs.changes.ContentRevision;
import com.intellij.openapi.vcs.changes.CurrentContentRevision;
import com.microsoft.alm.plugin.external.models.Workspace;
import com.microsoft.alm.plugin.idea.tfvc.core.revision.TFSContentRevision;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.ServerStatus;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.StatusProvider;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Adds changes to change log as the correct status
 */
class ChangelistBuilderStatusVisitor extends StatusProvider.StatusAdapter {
    @NotNull
    private final Project project;
    @NotNull
    private final ChangelistBuilder changelistBuilder;
    @Nullable
    private List<Workspace.Mapping> workspaceMappings;

    public ChangelistBuilderStatusVisitor(final @NotNull Project project,
                                          final @NotNull ChangelistBuilder changelistBuilder) {
        this.project = project;
        this.changelistBuilder = changelistBuilder;
    }

    public void checkedOutForEdit(final @NotNull FilePath localPath, final boolean localItemExists, final @NotNull ServerStatus serverStatus) {
        if (localItemExists) {
            final ContentRevision baseRevision = createBaseRevision(localPath, serverStatus);
            changelistBuilder.processChange(new Change(baseRevision, CurrentContentRevision.create(localPath)), TFSVcs.getKey());
        } else {
            changelistBuilder.processLocallyDeletedFile(localPath);
        }
    }

    public void scheduledForAddition(final @NotNull FilePath localPath,
                                     final boolean localItemExists,
                                     final @NotNull ServerStatus serverStatus) {
        if (localItemExists) {
            changelistBuilder.processChange(new Change(null, new CurrentContentRevision(localPath)), TFSVcs.getKey());
        } else {
            changelistBuilder.processLocallyDeletedFile(localPath);
        }
    }

    public void scheduledForDeletion(final @NotNull FilePath localPath,
                                     final boolean localItemExists,
                                     final @NotNull ServerStatus serverStatus) {
        changelistBuilder.processChange(new Change(createBaseRevision(localPath, serverStatus), null), TFSVcs.getKey());
    }

    public void renamedCheckedOut(final @NotNull FilePath localPath, final boolean localItemExists, final @NotNull ServerStatus serverStatus) {
        renamed(localPath, localItemExists, serverStatus);
    }

    public void renamed(final @NotNull FilePath localPath, final boolean localItemExists, final @NotNull ServerStatus serverStatus) {
        if (localItemExists) {
            final ContentRevision before = createBaseRevision(getOldPath(localPath, serverStatus), serverStatus);
            final ContentRevision after = CurrentContentRevision.create(localPath);
            changelistBuilder.processChange(new Change(before, after), TFSVcs.getKey());
        } else {
            changelistBuilder.processLocallyDeletedFile(localPath);
        }
    }

    public void unversioned(final @NotNull FilePath localPath, final boolean localItemExists, final @NotNull ServerStatus serverStatus) {
        if (localItemExists) {
            changelistBuilder.processUnversionedFile(localPath);
        } else {
            // for files that were deleted w/o using the VCS
            changelistBuilder.processLocallyDeletedFile(localPath);
        }
    }

    public void undeleted(final @NotNull FilePath localPath, final boolean localItemExists, final @NotNull ServerStatus serverStatus) {
        checkedOutForEdit(localPath, localItemExists, serverStatus);
    }

    /**
     * Creates the revision the pending change is based on. The whole changelist is rebuilt often, so nothing here may
     * run a command for a particular file: everything is known from the pending change itself.
     *
     * @param basePath local path the base revision is shown with.
     */
    private ContentRevision createBaseRevision(final FilePath basePath, final ServerStatus serverStatus) {
        // At the base version a moved item is known to the server only by its old path.
        return serverStatus.isMoved()
                ? TFSContentRevision.createRenameRevision(
                        project, basePath, serverStatus.localVer, serverStatus.modicationDate, serverStatus.sourceItem)
                : TFSContentRevision.create(project, basePath, serverStatus.localVer, serverStatus.modicationDate);
    }

    /**
     * Determines the local path the item had before it was moved. It's the current path if the old one isn't available,
     * i.e. if the item was moved from a folder that isn't mapped.
     */
    private FilePath getOldPath(final FilePath localPath, final ServerStatus serverStatus) {
        if (!serverStatus.isMoved()) {
            return localPath;
        }

        final String oldPath =
                TfsFileUtil.translateServerItemToLocalItem(getWorkspaceMappings(), serverStatus.sourceItem, false);
        return oldPath == null ? localPath : VersionControlPath.getFilePath(oldPath, localPath.isDirectory());
    }

    private List<Workspace.Mapping> getWorkspaceMappings() {
        if (workspaceMappings == null) {
            final Workspace workspace = TfvcWorkspaceLocator.getPartialWorkspace(project, false);
            workspaceMappings = workspace == null ? Collections.emptyList() : workspace.getMappings();
        }
        return workspaceMappings;
    }
}
