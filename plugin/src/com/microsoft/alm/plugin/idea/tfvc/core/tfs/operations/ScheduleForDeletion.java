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

package com.microsoft.alm.plugin.idea.tfvc.core.tfs.operations;

import com.intellij.openapi.diagnostic.ControlFlowException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.util.containers.CollectionFactory;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.external.models.ServerStatusType;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcClient;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcDeleteResult;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.ServerStatus;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.StatusProvider;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.tfs.model.connector.TfsLocalPath;
import com.microsoft.tfs.model.connector.TfsPath;
import com.microsoft.tfs.model.connector.TfsServerPath;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deletes a list of files through TFVC. The files are already missing on the disk.
 */
public class ScheduleForDeletion {
    public static final Logger logger = LoggerFactory.getLogger(ScheduleForDeletion.class);

    public static Collection<VcsException> execute(final Project project, final List<? extends FilePath> files) {
        final Collection<VcsException> errors = new ArrayList<>();
        try {
            deleteFiles(project, files);
        } catch (final IOException | RuntimeException e) {
            if (e instanceof ControlFlowException) {
                throw (RuntimeException) e;
            }

            logger.warn("Failed to delete the missing files", e);
            errors.add(TFSVcs.convertToVcsException(e));
        } finally {
            // a deleted directory has more items than the list contains
            TfsFileUtil.markDirtyRecursively(project, new ArrayList<>(files));
        }

        return errors;
    }

    private static void deleteFiles(final Project project, final List<? extends FilePath> files) throws IOException {
        final ServerContext context = TFSVcs.getInstance(project).getServerContext(true);
        final TfvcClient client = TfvcClient.getInstance();
        final List<PendingChange> pendingChanges = client.getStatusForFiles(
                project,
                context,
                files.stream().map(FilePath::getPath).collect(Collectors.toList()));
        if (pendingChanges == null) {
            return; // the license agreement of the client hasn't been accepted
        }

        // TFVC doesn't delete an item that has other changes, so they have to be undone first
        final List<TfsPath> itemsToUndo = new ArrayList<>();
        final List<TfsPath> itemsToDelete = new ArrayList<>();
        for (final PendingChange pendingChange : pendingChanges) {
            final TfsLocalPath localItem = TfsFileUtil.createLocalPath(pendingChange.getLocalItem());
            StatusProvider.visitByStatus(new StatusProvider.StatusAdapter() {
                @Override
                public void unversioned(final @NotNull FilePath localPath, final boolean localItemExists,
                                        final @NotNull ServerStatus serverStatus) {
                    // TFVC has noticed that the file is missing, and has to be told that it isn't needed anymore
                    if (pendingChange.getChangeTypes().contains(ServerStatusType.DELETE)) {
                        itemsToDelete.add(localItem);
                    }
                }

                @Override
                public void checkedOutForEdit(final @NotNull FilePath localPath, final boolean localItemExists,
                                              final @NotNull ServerStatus serverStatus) {
                    itemsToUndo.add(localItem);
                    itemsToDelete.add(localItem);
                }

                @Override
                public void locked(final @NotNull FilePath localPath, final boolean localItemExists,
                                   final @NotNull ServerStatus serverStatus) {
                    itemsToDelete.add(localItem);
                }

                @Override
                public void scheduledForAddition(final @NotNull FilePath localPath, final boolean localItemExists,
                                                 final @NotNull ServerStatus serverStatus) {
                    itemsToUndo.add(localItem);
                }

                @Override
                public void renamed(final @NotNull FilePath localPath, final boolean localItemExists,
                                    final @NotNull ServerStatus serverStatus) {
                    itemsToUndo.add(localItem);
                    // undo returns the item to its old place, so that's where it has to be deleted
                    itemsToDelete.add(serverStatus.isMoved()
                            ? new TfsServerPath(pendingChange.getWorkspace(), serverStatus.sourceItem)
                            : localItem);
                }

                @Override
                public void renamedCheckedOut(final @NotNull FilePath localPath, final boolean localItemExists,
                                              final @NotNull ServerStatus serverStatus) {
                    renamed(localPath, localItemExists, serverStatus);
                }

                @Override
                public void undeleted(final @NotNull FilePath localPath, final boolean localItemExists,
                                      final @NotNull ServerStatus serverStatus) {
                    itemsToUndo.add(localItem); // it's deleted again after that
                }
            }, pendingChange);
        }

        final Set<String> changedPaths = CollectionFactory.createFilePathSet();
        for (final PendingChange pendingChange : pendingChanges) {
            changedPaths.add(FileUtil.toSystemIndependentName(pendingChange.getLocalItem()));
        }
        for (final FilePath file : files) {
            if (!changedPaths.contains(file.getPath())) {
                itemsToDelete.add(TfsFileUtil.createLocalPath(file));
            }
        }

        if (!itemsToUndo.isEmpty()) {
            logger.info("Undoing changes of {} missing items", itemsToUndo.size());
            client.undoLocalChanges(project, context, itemsToUndo);
        }

        if (!itemsToDelete.isEmpty()) {
            final TfvcDeleteResult deleteResult =
                    client.deleteFilesRecursively(project, context, TfsFileUtil.withoutNestedItems(itemsToDelete));
            deleteResult.throwIfErrorMessagesAreNotEmpty();
            deleteResult.throwIfNotFoundPathsAreNotEmpty();
        }
    }
}
