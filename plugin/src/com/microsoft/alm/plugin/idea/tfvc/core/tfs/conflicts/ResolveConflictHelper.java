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

import com.google.common.annotations.VisibleForTesting;import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.changes.CurrentContentRevision;
import com.intellij.openapi.vcs.update.FileGroup;
import com.intellij.openapi.vcs.update.UpdatedFiles;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.Pair;
import com.intellij.openapi.util.ThrowableComputable;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.vcsUtil.VcsUtil;
import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.common.utils.SystemHelper;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.commands.ResolveConflictsCommand;
import com.microsoft.alm.plugin.external.models.ChangeSet;
import com.microsoft.alm.plugin.external.models.Conflict;
import com.microsoft.alm.plugin.external.models.MergeConflict;
import com.microsoft.alm.plugin.external.models.MergeMapping;
import com.microsoft.alm.plugin.external.models.MergeResults;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.external.models.RenameConflict;
import com.microsoft.alm.plugin.external.models.ServerStatusType;
import com.microsoft.alm.plugin.external.models.VersionSpec;
import com.microsoft.alm.plugin.external.utils.CommandUtils;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.services.LocalizationServiceImpl;
import com.microsoft.alm.plugin.idea.common.ui.common.ModelValidationInfo;
import com.microsoft.alm.plugin.idea.common.utils.IdeaHelper;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcClient;
import com.microsoft.alm.plugin.idea.tfvc.core.revision.TFSContentRevision;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import com.microsoft.alm.plugin.idea.tfvc.exceptions.MergeFailedException;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ContentTriplet;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.NameMergerResolution;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ResolveConflictsModel;
import org.apache.commons.lang.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Helper to resolve conflicts found when updating TFVC files
 */
public class ResolveConflictHelper {
    private static final Logger logger = LoggerFactory.getLogger(ResolveConflictHelper.class);

    /**
     * The conflicts of merges that are not resolved yet. "tf merge" is the only command that tells their sources, so they
     * are kept for the case that the user resolves the conflicts later.
     */
    private static final Key<List<MergeMapping>> UNRESOLVED_MERGES = Key.create("com.microsoft.alm.tfvc.UnresolvedMerges");

    @NotNull
    private final Project project;
    @Nullable
    private final UpdatedFiles updatedFiles;
    @NotNull
    private final List<String> updateRoots;
    @Nullable
    private final MergeResults mergeResults;
    // All the merges this helper has found conflicts of
    private final Set<MergeMapping> foundMerges = Collections.synchronizedSet(new HashSet<>());

    public ResolveConflictHelper(final Project project,
                                 final UpdatedFiles updatedFiles,
                                 final List<String> updateRoots) {
        this(project, updatedFiles, updateRoots, null);
    }

    public ResolveConflictHelper(@NotNull final Project project,
                                 @Nullable final UpdatedFiles updatedFiles,
                                 final List<String> updateRoots,
                                 final MergeResults mergeResults) {
        this.project = project;
        this.updatedFiles = updatedFiles;
        this.updateRoots = updateRoots;
        this.mergeResults = mergeResults;
    }

    /**
     * Determines which type of merge conflict is present (content or name) and then gives the user the ability to resolve the issue
     *
     * @param conflict
     * @param model
     * @throws VcsException
     */
    public void acceptMerge(final @NotNull Conflict conflict, final ResolveConflictsModel model) throws VcsException {
        logger.info(String.format("Merging changes for file %s", conflict.getLocalPath()));
        final File conflictPath = new File(conflict.getLocalPath());
        final ServerContext context = TFSVcs.getInstance(project).getServerContext(false);

        // Make sure that a merge is allowed
        if (conflict.getType() == Conflict.ConflictType.WRITABLE) {
            throw new MergeFailedException(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_WRITABLE), true);
        }
        if (isOtherSideUnknown(conflict)) {
            throw new MergeFailedException(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_UNKNOWN), true);
        }
        if (isDeleteConflict(conflict)) {
            throw new MergeFailedException(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_DELETION), true);
        }

        final FilePath localPath = VersionControlPath.getFilePath(conflict.getLocalPath(), conflictPath.isDirectory());
        ContentTriplet contentTriplet = null;
        NameMergerResolution nameMergerResolution = null;

        // only get file contents if a content conflict exists
        // need to do this before any rename changes take place b/c it could overwrite the contents of the file
        if (isContentConflict(conflict)) {
            logger.info("Content conflict have been found so getting file contents");
            contentTriplet = populateThreeWayDiffWithProgress(conflict, conflictPath, localPath, context);
        }

        if (isNameConflict(conflict)) {
            logger.info("Rename conflict have been found so getting new name from user");
            nameMergerResolution = getMergedNameFromUser((RenameConflict) conflict);
            if (nameMergerResolution == null) {
                // User canceled
                return;
            }
        }

        if (isNameConflict(conflict) && isContentConflict(conflict)) {
            logger.info("Both conflict types found");
            processBothConflicts(conflict, context, model, conflictPath, contentTriplet, nameMergerResolution);
        } else if (isNameConflict(conflict)) {
            logger.info("Naming conflict found");
            processRenameConflict(conflict, context, model, nameMergerResolution);
        } else if (isContentConflict(conflict)) {
            logger.info("Content conflict found");
            processContentConflict(context, model, contentTriplet, localPath, nameMergerResolution);
        } else {
            logger.error("Unknown conflict state");
        }
    }

    /**
     * Process a conflict that has both rename and content conflicts
     *
     * @param conflict
     * @param context
     * @param model
     * @param conflictPath
     * @param contentTriplet
     * @throws VcsException
     */
    @VisibleForTesting
    protected void processBothConflicts(final Conflict conflict, final ServerContext context,
                                        final ResolveConflictsModel model, final File conflictPath,
                                        @Nullable final ContentTriplet contentTriplet,
                                        final NameMergerResolution nameMergerResolution) throws VcsException {
        // take their name
        if (nameMergerResolution != null && nameMergerResolution.userChoseTheirs()) {
            logger.debug("Taking their name before processing content conflict");
            // resolve name conflict but do not update updatedFiles yet because content conflict still needs resolved
            resolveConflictWithProgress(conflict.getLocalPath(), ResolveConflictsCommand.AutoResolveType.TakeTheirs, context, model, false, nameMergerResolution);
            processContentConflict(context, model, contentTriplet,
                    VersionControlPath.getFilePath(nameMergerResolution.getResolvedLocalPath(), conflictPath.isDirectory()),
                    nameMergerResolution);
        } else {
            // keep your name so just skip to content resolution which will do the resolve for you (it always does KeepYours)
            logger.debug("Keeping your name so continue to content conflict");
            processContentConflict(context, model, contentTriplet,
                    VersionControlPath.getFilePath(conflict.getLocalPath(), conflictPath.isDirectory()), nameMergerResolution);
        }
    }

    private NameMergerResolution getMergedNameFromUser(final RenameConflict renameConflict) {
        logger.info("Ask the user which name choice they want: theirs or mine");
        final String theirNameChoice;
        final String myNameChoice;
        if (renameConflict instanceof MergeConflict) {
            final MergeConflict mergeConflict = (MergeConflict) renameConflict;
            theirNameChoice = mergeConflict.getMapping().getFromServerItem();
            myNameChoice = mergeConflict.getMapping().getToServerItem();
        } else {
            theirNameChoice = renameConflict.getServerPath();
            myNameChoice = renameConflict.getLocalPath();
        }
        logger.info(" - theirNameChoice: " + theirNameChoice);
        logger.info(" - myNameChoice: " + myNameChoice);

        final String mergedServerPath = ConflictsEnvironment.getNameMerger().mergeName(myNameChoice, theirNameChoice, project);
        if (mergedServerPath == null) {
            // user cancelled
            logger.warn("User canceled rename merge");
            return null;
        }
        logger.info("User chose: " + mergedServerPath);

        return new NameMergerResolution(theirNameChoice, myNameChoice, mergedServerPath);
    }


    /**
     * Process a rename conflict specifically
     *
     * @param conflict
     * @param context
     * @param model
     * @throws VcsException
     */
    @VisibleForTesting
    protected void processRenameConflict(final Conflict conflict, final ServerContext context, final ResolveConflictsModel model,
                                         final NameMergerResolution nameMergerResolution) throws VcsException {
        // take their name
        if (nameMergerResolution != null && nameMergerResolution.userChoseTheirs()) {
            logger.debug("Taking their name");
            resolveConflictWithProgress(conflict.getLocalPath(), nameMergerResolution.getTheirNameChoice(),
                    ResolveConflictsCommand.AutoResolveType.TakeTheirs, context, model, true, nameMergerResolution);
        } else {
            // keep your name
            logger.debug("Keeping your name");
            resolveConflictWithProgress(conflict.getLocalPath(), ResolveConflictsCommand.AutoResolveType.KeepYours,
                    context, model, true, nameMergerResolution);
        }
    }

    /**
     * Process a content conflict specifically
     *
     * @param context
     * @param model
     * @param contentTriplet
     * @param localPath
     * @throws VcsException
     */
    @VisibleForTesting
    protected void processContentConflict(final ServerContext context, final ResolveConflictsModel model,
                                          final ContentTriplet contentTriplet, final FilePath localPath,
                                          final NameMergerResolution nameMergerResolution) throws VcsException {
        boolean resolved = true;
        if (contentTriplet != null) {
            final File localFile = new File(localPath.getPath());
            ArgumentHelper.checkIfFile(localFile);
            VirtualFile vFile = VcsUtil.getVirtualFileWithRefresh(localFile);
            if (vFile != null) {
                try {
                    TfsFileUtil.setReadOnly(vFile, false);
                    // opens dialog for merge
                    resolved = ConflictsEnvironment.getContentMerger()
                            .mergeContent(contentTriplet, project, vFile, null);
                } catch (IOException e) {
                    throw new VcsException(e);
                }
            } else {
                throw new VcsException(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_LOAD_FAILED, localPath.getPresentableUrl()));
            }
        }

        if (resolved) {
            resolveConflictWithProgress(localPath.getPath(), ResolveConflictsCommand.AutoResolveType.KeepYours, context, model, true, nameMergerResolution);
        } else {
            logger.warn("Conflict merge was aborted by user");
        }
    }

    @VisibleForTesting
    protected void resolveConflictWithProgress(final String localPath, final ResolveConflictsCommand.AutoResolveType type,
                                               final ServerContext context, final ResolveConflictsModel model,
                                               final boolean updateFiles, final NameMergerResolution nameMergerResolution) throws VcsException {
        resolveConflictWithProgress(localPath, localPath, type, context, model, updateFiles, nameMergerResolution);
    }

    @VisibleForTesting
    protected void resolveConflictWithProgress(final String localPath, final String updatedPath,
                                               final ResolveConflictsCommand.AutoResolveType type,
                                               final ServerContext context,
                                               final ResolveConflictsModel model,
                                               final boolean updateFiles,
                                               final NameMergerResolution nameMergerResolution) throws VcsException {
        final ThrowableComputable<Void, VcsException> resolveRunnable = () -> {
            resolveConflict(localPath, updatedPath, type, context, model, updateFiles, nameMergerResolution);
            return null;
        };
        ProgressManager.getInstance().runProcessWithProgressSynchronously(resolveRunnable, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_RESOLVING_PROGRESS_BAR), false, project);

        // The following code is in this method instead of resolveConflict so that it will be called from tests
        if (nameMergerResolution != null && StringUtils.isEmpty(nameMergerResolution.getResolvedLocalPath())) {
            // If we didn't get back what we expected from resolving the conflict, just default to the path we have
            nameMergerResolution.setResolvedLocalPath(nameMergerResolution.getUserSelection());
        }
    }

    /**
     * Resolve a conflict based on the given local path, update the updatedFiles if needed with the updated local path (this is needed for renames where the local path changes once a resolve takes place),
     * then reload the conflicts
     *
     * @param localPath
     * @param updatedPath
     * @param type
     * @param context
     * @param model
     * @param updateFiles
     * @throws VcsException
     */
    @VisibleForTesting
    protected void resolveConflict(final String localPath, final String updatedPath,
                                   final ResolveConflictsCommand.AutoResolveType type, final ServerContext context,
                                   final ResolveConflictsModel model, final boolean updateFiles,
                                   final NameMergerResolution nameMergerResolution) throws VcsException {
        IdeaHelper.setProgress(ProgressManager.getInstance().getProgressIndicator(), 0.1, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_RESOLVING_STATUS, localPath));

        try {
            final List<Conflict> resolvedConflicts = CommandUtils.resolveConflictsByPath(context, Arrays.asList(localPath), type);
            if (resolvedConflicts.size() == 1 && nameMergerResolution != null) {
                // Use the local path returned by the Resolve command for future needs.
                // We need this in cases where their is a MERGE and a RENAME
                nameMergerResolution.setResolvedLocalPath(resolvedConflicts.get(0).getLocalPath());
            }

            if (updateFiles && updatedFiles != null) {
                // use local path from conflict to update list because results from command gives server name even if you keep your own change
                updatedFiles.getGroupById(FileGroup.MERGED_ID).add(updatedPath, TFSVcs.getKey(), null);
            }

            // update progress
            IdeaHelper.setProgress(ProgressManager.getInstance().getProgressIndicator(), 0.5, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_RESOLVING_REFRESH));

            // reload conflicts
            findConflicts(model);
        } catch (VcsException e) {
            throw e;
        } catch (Exception e) {
            logger.warn("Error while resolving conflict", e);
            throw new VcsException(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR, localPath, getMessage(e)));
        }
    }

    @VisibleForTesting
    protected ContentTriplet populateThreeWayDiffWithProgress(final Conflict conflict, final File conflictPath,
                                                              final FilePath localPath, final ServerContext context) throws VcsException {
        final ContentTriplet contentTriplet = new ContentTriplet();
        final ThrowableComputable<Void, VcsException> runnable = () -> {
            populateThreeWayDiff(conflict, conflictPath, localPath, context, contentTriplet);
            return null;
        };
        ProgressManager.getInstance().runProcessWithProgressSynchronously(runnable, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_LOADING), false, project);
        return contentTriplet;
    }

    /**
     * Gets contents for the 3 way diff
     *
     * @param conflict
     * @param conflictPath
     * @param localPath
     * @param context
     * @return
     * @throws VcsException
     */
    @VisibleForTesting
    protected void populateThreeWayDiff(final Conflict conflict, final File conflictPath, final FilePath localPath,
                                        final ServerContext context, final ContentTriplet contentTriplet) throws VcsException {
        // virtual file can be out of the current project so force its discovery
        TfsFileUtil.refreshAndFindFile(localPath);

        // update progress
        IdeaHelper.setProgress(ProgressManager.getInstance().getProgressIndicator(), 0.1, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ORIGINAL));

        try {
            // only get diff contents if it is an edited file
            if (conflictPath.isFile()) {
                final String original;
                final String serverChanges;
                final String myLocalChanges;

                String conflictLocalPath = conflict.getLocalPath();
                List<PendingChange> pendingChange = TfvcClient.getInstance()
                        .getStatusForFiles(project, context, Collections.singletonList(conflictLocalPath));
                if (pendingChange.size() > 1) {
                    logger.warn(
                            "Count of local changes for file \"{}\" is greater than 1: {}",
                            conflictLocalPath,
                            pendingChange.size());
                }
                PendingChange originalChange = pendingChange.size() > 0 ? pendingChange.get(0) : null;
                if (isMergeConflict(conflict, null)) {
                    final String workingFolder = localPath.isDirectory() ?
                            localPath.getPath() :
                            localPath.getParentPath().getPath();
                    final MergeConflict mergeConflict = (MergeConflict) conflict;
                    final String sourcePath = mergeConflict.getMapping().getFromServerItem();
                    final String targetPath = mergeConflict.getMapping().getToServerItem();
                    final Pair<String, Integer> base = CommandUtils.getMergeBase(context, workingFolder, sourcePath, targetPath);
                    // usually there is no pending change of the file until the conflict is resolved
                    final String date = originalChange != null ? originalChange.getDate() : StringUtils.EMPTY;

                    original = base != null
                            ? TFSContentRevision.createRenameRevision(project, localPath, base.second, date, base.first).getContent()
                            : null;
                    serverChanges = TFSContentRevision.createRenameRevision(project, localPath,
                            getMergeFromVersion(mergeConflict), date, sourcePath).getContent();
                    myLocalChanges = CurrentContentRevision.create(localPath).getContent();
                } else {
                    // get original contents of file
                    if (originalChange != null) {
                        final int version = Integer.parseInt(originalChange.getVersion());
                        if (isNameConflict(conflict)) {
                            final FilePath renamePath = VersionControlPath.getFilePath(conflictLocalPath, conflictPath.isDirectory());
                            original = TFSContentRevision.createRenameRevision(project, renamePath,
                                    version, originalChange.getDate(), ((RenameConflict) conflict).getOldPath()).getContent();
                        } else {
                            original = TFSContentRevision.create(project, localPath,
                                    version, originalChange.getDate()).getContent();
                        }
                    } else {
                        original = null;
                    }

                    // update progress
                    IdeaHelper.setProgress(ProgressManager.getInstance().getProgressIndicator(), 0.5, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_SERVER));

                    // get content from local file
                    myLocalChanges = CurrentContentRevision.create(localPath).getContent();

                    // get content from server
                    if (isNameConflict(conflict)) {
                        final ChangeSet serverChange = CommandUtils.getLastHistoryEntryForAnyUser(context, ((RenameConflict) conflict).getServerPath());
                        final FilePath renamePath = VersionControlPath.getFilePath(conflictLocalPath, conflictPath.isDirectory());
                        serverChanges = TFSContentRevision.createRenameRevision(project, renamePath, serverChange.getIdAsInt(), serverChange.getDate(), ((RenameConflict) conflict).getServerPath()).getContent();
                    } else {
                        final ChangeSet serverChange = CommandUtils.getLastHistoryEntryForAnyUser(context, conflictLocalPath);
                        if (originalChange != null && CommandUtils.isMergeUnresolved(originalChange.getChangeTypes(),
                                SystemHelper.toInt(originalChange.getVersion(), 0), serverChange.getIdAsInt())) {
                            // The other side is not the last version of this file, so the changes of the source would be lost
                            throw new MergeFailedException(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_UNKNOWN), true);
                        }
                        serverChanges = TFSContentRevision.create(project, localPath, serverChange.getIdAsInt(), serverChange.getDate()).getContent();
                    }
                }

                contentTriplet.baseContent = original != null ? original : StringUtils.EMPTY;
                contentTriplet.localContent = myLocalChanges != null ? myLocalChanges : StringUtils.EMPTY;
                contentTriplet.serverContent = serverChanges != null ? serverChanges : StringUtils.EMPTY;
            }
        } catch (MergeFailedException e) {
            throw e;
        } catch (Exception e) {
            logger.warn("Error loading contents for files", e);
            throw new VcsException(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_LOAD_FAILED, localPath.getPresentableUrl(), getMessage(e)));
        }
    }

    public void acceptChanges(final @NotNull String conflict, final ResolveConflictsCommand.AutoResolveType type) {
        if (type == ResolveConflictsCommand.AutoResolveType.TakeTheirs) {
            acceptTheirs(conflict);
        } else if (type == ResolveConflictsCommand.AutoResolveType.KeepYours) {
            acceptYours(conflict);
        }
    }

    public void acceptYours(final @NotNull String conflict) {
        // treat just like skip
        skip(conflict);
    }

    public void acceptTheirs(final @NotNull String conflict) {
        if (updatedFiles != null) {
            //TODO create version number
            updatedFiles.getGroupById(FileGroup.UPDATED_ID).add(conflict, TFSVcs.getKey(), null);
        }
    }

    public void skip(final @NotNull String conflict) {
        if (updatedFiles != null) {
            // JetBrains used null for version number in this case
            updatedFiles.getGroupById(FileGroup.SKIPPED_ID).add(conflict, TFSVcs.getKey(), null);
        }
    }

    public void skip(final @NotNull List<Conflict> conflicts) {
        for (final Conflict conflict : conflicts) {
            // JetBrains used null for version number in this case
            skip(conflict.getLocalPath());
        }
    }

    private static boolean isOtherSideUnknown(final @NotNull Conflict conflict) {
        switch (conflict.getType()) {
            case RENAME:
            case NAME_AND_CONTENT:
                return !(conflict instanceof RenameConflict);
            case MERGE:
                return !(conflict instanceof MergeConflict);
            default:
                return false;
        }
    }

    public static boolean isNameConflict(final @NotNull Conflict conflict) {
        // Return true if this is a Rename conflict, Name and Content conflict, or a Merge(with rename) conflict
        return Conflict.ConflictType.RENAME.equals(conflict.getType()) ||
                Conflict.ConflictType.NAME_AND_CONTENT.equals(conflict.getType()) ||
                isMergeConflict(conflict, ServerStatusType.RENAME);
    }

    public static boolean isContentConflict(final @NotNull Conflict conflict) {
        // Return true if this is a content conflict, Name and Content conflict, or a Merge(with edit) conflict
        return Conflict.ConflictType.CONTENT.equals(conflict.getType()) ||
                Conflict.ConflictType.NAME_AND_CONTENT.equals(conflict.getType()) ||
                isMergeConflict(conflict, ServerStatusType.EDIT);
    }

    public static boolean isDeleteConflict(final @NotNull Conflict conflict) {
        // Return true if this is a Rename conflict, Name and Content conflict, or a Merge(with rename) conflict
        return Conflict.ConflictType.DELETE.equals(conflict.getType()) ||
                Conflict.ConflictType.DELETE_TARGET.equals(conflict.getType()) ||
                isMergeConflict(conflict, ServerStatusType.DELETE) ||
                isMergeConflict(conflict, ServerStatusType.UNDELETE);
    }

    public static boolean isMergeConflict(final @NotNull Conflict conflict, final @Nullable ServerStatusType matchingChangeType) {
        // The source of a merge may be unknown
        if (conflict instanceof MergeConflict) {
            final MergeConflict mergeConflict = (MergeConflict) conflict;
            if (matchingChangeType != null) {
                return mergeConflict.getMapping().getChangeTypes().contains(matchingChangeType);
            }

            return true;
        }
        return false;
    }

    public static int getMergeFromVersion(final MergeConflict mergeConflict) {
        if (mergeConflict == null || mergeConflict.getMapping() == null ||
                mergeConflict.getMapping().getFromServerItemVersion() == null ||
                mergeConflict.getMapping().getFromServerItemVersion().getEnd().getType() != VersionSpec.Type.Changeset) {
            logger.warn("The merge conflict does not contain the correct From Version Range (End).");
            throw new IllegalArgumentException("mergeConflict");
        }
        return SystemHelper.toInt(mergeConflict.getMapping().getFromServerItemVersion().getEnd().getValue(), 0);
    }

    /**
     * Resolve the conflicts based on auto resolve type and then refresh the table model to update the list of conflicts
     *
     * @param conflicts
     * @param type
     */
    public void acceptChangeAsync(final List<Conflict> conflicts, final ResolveConflictsCommand.AutoResolveType type, final ResolveConflictsModel model) {
        logger.info(String.format("Accepting changes to %s for file %s", type.name(), Arrays.toString(conflicts.toArray())));
        final Task.Backgroundable loadConflictsTask = new Task.Backgroundable(project, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_RESOLVING_PROGRESS_BAR),
                true) {

            @Override
            public void run(@NotNull final ProgressIndicator progressIndicator) {
                acceptChange(conflicts, progressIndicator, project, type, model);
            }
        };
        loadConflictsTask.queue();
    }

    @VisibleForTesting
    protected void acceptChange(final List<Conflict> conflicts, final ProgressIndicator progressIndicator, final Project project, final ResolveConflictsCommand.AutoResolveType type, final ResolveConflictsModel model) {
        for (final Conflict conflict : conflicts) {
            try {
                progressIndicator.setText(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_RESOLVING_STATUS, conflict.getLocalPath()));
                final List<Conflict> resolved = CommandUtils.resolveConflictsByConflict(TFSVcs.getInstance(project).getServerContext(false), Arrays.asList(conflict), type);

                // check if error is a rename so the correct file name is displayed in the Update Info tab
                if (resolved != null && resolved.size() > 0) {
                    if (conflict instanceof RenameConflict && ResolveConflictsCommand.AutoResolveType.TakeTheirs.equals(type)) {
                        acceptChanges(((RenameConflict) conflict).getServerPath(), type);
                    } else {
                        acceptChanges(conflict.getLocalPath(), type);
                    }
                } else {
                    skip(Arrays.asList(conflict));
                }
            } catch (Exception e) {
                logger.warn("Error while handling merge resolution", e);
                model.addError(ModelValidationInfo.createWithMessage(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR, conflict.getLocalPath(), getMessage(e))));
            }
        }

        // update status bar
        IdeaHelper.setProgress(progressIndicator, 0.5, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_RESOLVING_REFRESH));

        try {
            // refresh conflicts so resolved ones are removed
            findConflicts(model);
        } catch (VcsException e) {
            model.addError(ModelValidationInfo.createWithMessage(e.getMessage()));
        }
    }

    private static String getMessage(final Exception error) {
        return LocalizationServiceImpl.getInstance().getExceptionMessage(error);
    }

    /**
     * Returns the results of the current merge and the unresolved ones of the previous merges.
     */
    @Nullable
    private MergeResults getKnownMerges() {
        final List<MergeMapping> unresolvedMerges = project.getUserData(UNRESOLVED_MERGES);
        if (unresolvedMerges == null || unresolvedMerges.isEmpty()) {
            return mergeResults;
        }

        // The first mapping of a file is used, so the current merge goes first
        final Set<MergeMapping> mappings = new LinkedHashSet<>();
        if (mergeResults != null) {
            mappings.addAll(mergeResults.getMappings());
        }
        mappings.addAll(unresolvedMerges);
        return new MergeResults(new ArrayList<>(mappings), Collections.emptyList(), Collections.emptyList());
    }

    private void rememberUnresolvedMerges(final List<Conflict> conflicts) {
        final List<MergeMapping> unresolvedMerges = new ArrayList<>();
        for (final Conflict conflict : conflicts) {
            if (conflict instanceof MergeConflict) {
                unresolvedMerges.add(((MergeConflict) conflict).getMapping());
            }
        }
        foundMerges.addAll(unresolvedMerges);

        final List<MergeMapping> previousMerges = project.getUserData(UNRESOLVED_MERGES);
        if (previousMerges != null) {
            // The conflicts found before are resolved now, the others may be outside of the roots
            previousMerges.stream().filter(merge -> !foundMerges.contains(merge)).forEach(unresolvedMerges::add);
        }
        project.putUserData(UNRESOLVED_MERGES, unresolvedMerges.isEmpty() ? null : unresolvedMerges);
    }

    /**
     * Call command to find conflicts and add to table model
     * <p/>
     * Should always be called on a background thread!
     */
    public void findConflicts(final ResolveConflictsModel model) throws VcsException {
        final List<Conflict> conflicts = new ArrayList<Conflict>();
        try {
            final MergeResults knownMerges = getKnownMerges();
            for (final String updatePath : updateRoots) {
                conflicts.addAll(CommandUtils.getConflicts(TFSVcs.getInstance(project).getServerContext(false), updatePath, knownMerges));
            }
            rememberUnresolvedMerges(conflicts);
        } catch (Exception e) {
            logger.warn("Error while finding conflicts", e);
            throw new VcsException(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_LOAD_ERROR));
        }

        // sort results based on path
        Collections.sort(conflicts, new Comparator<Conflict>() {
            @Override
            public int compare(Conflict conflict1, Conflict conflict2) {
                return conflict1.getLocalPath().compareToIgnoreCase(conflict2.getLocalPath());
            }
        });

        IdeaHelper.runOnUIThread(new Runnable() {
            @Override
            public void run() {
                model.getConflictsTableModel().setConflicts(conflicts);
            }
        }, true);
    }
}
