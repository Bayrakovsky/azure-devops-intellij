// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.command.undo.DocumentReference;
import com.intellij.openapi.command.undo.DocumentReferenceManager;
import com.intellij.openapi.command.undo.UndoManager;
import com.intellij.openapi.diagnostic.ControlFlowException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.LocalFilePath;
import com.intellij.openapi.vcs.VcsShowConfirmationOption;
import com.intellij.openapi.vfs.LocalFileOperationsHandler;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.util.ThrowableConsumer;
import com.microsoft.alm.helpers.Path;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.commands.ToolEulaNotAcceptedException;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.external.models.ServerStatusType;
import com.microsoft.alm.plugin.idea.common.services.LocalizationServiceImpl;
import com.microsoft.alm.plugin.idea.common.utils.VcsHelper;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.ServerStatus;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.StatusProvider;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.StatusVisitor;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TFVCUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.alm.plugin.idea.tfvc.ui.settings.EULADialog;
import com.microsoft.alm.plugin.idea.tfvc.ui.settings.LicenseKind;
import com.microsoft.tfs.model.connector.TfsLocalPath;
import com.microsoft.tfs.model.connector.TfsPath;
import com.microsoft.tfs.model.connector.TfsServerPath;
import com.microsoft.tfs.model.connector.TfvcRenameResult;
import org.apache.commons.lang.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Listener that intercepts file system actions and executes the appropriate TFVC command if needed
 */
public class TFSFileSystemListener implements LocalFileOperationsHandler, Disposable {
    private static final Logger ourLogger = LoggerFactory.getLogger(TFSFileSystemListener.class);

    @NotNull
    private final Project myProject;

    public TFSFileSystemListener(@NotNull Project project) {
        myProject = project;
        LocalFileSystem.getInstance().registerAuxiliaryFileOperationsHandler(this);
    }

    @Override
    public void dispose() {
        LocalFileSystem.getInstance().unregisterAuxiliaryFileOperationsHandler(this);
    }

    @Override
    public boolean delete(@NotNull final VirtualFile virtualFile) throws IOException {
        try {
            return deleteFromTfvc(virtualFile);
        } catch (RuntimeException e) {
            throw toIOException("Couldn't delete \"" + virtualFile.getPath() + "\" from TFVC", e);
        }
    }

    private boolean deleteFromTfvc(@NotNull final VirtualFile virtualFile) throws IOException {
        long startTime = System.nanoTime();
        ourLogger.trace("Delete command started for file " + virtualFile);

        final TFSVcs vcs = VcsHelper.getTFSVcsByPath(virtualFile);
        // no TFSVcs so not a TFVC project so do nothing
        if (vcs == null) {
            ourLogger.info("Not a TFVC project so not doing a TFVC delete");
            return false;
        }

        if (TFVCUtil.isInvalidTFVCPath(vcs, new LocalFilePath(virtualFile.getPath(), virtualFile.isDirectory()))) {
            ourLogger.warn("Invalid file name for TFVC, so not performing TFVC delete: {}", virtualFile.getPath());
            return false;
        }

        // do nothing with TFVC if the user chooses not to
        final VcsShowConfirmationOption.Value value = vcs.getDeleteConfirmation().getValue();
        if (VcsShowConfirmationOption.Value.DO_NOTHING_SILENTLY.equals(value)) {
            ourLogger.info("Don't delete file from TFVC: " + virtualFile.getPath());
            return false;
        }

        ourLogger.info("Deleting file with TFVC: " + virtualFile.getPath());
        final Project currentProject = vcs.getProject();

        // TODO: Currently, we cannot allow the users to undo directory deletion, because there's no non-recursive
        // `tf undo` command. In future, we may allow this after we drop legacy client support and add a undo command
        // that won't touch the disk at all.
        //
        // Currently, `tf undo` will always try to restore the whole directory (with ALL the files) which breaks the
        // undo behavior.
        if (virtualFile.isDirectory()) {
            ourLogger.info("Marking operation as non-undoable since directory \"{}\" is deleted", virtualFile);
            DocumentReference ref = DocumentReferenceManager.getInstance().create(virtualFile);
            UndoManager.getInstance(currentProject).nonundoableActionPerformed(ref, false);
        }

        TfvcClient tfvcClient = TfvcClient.getInstance();
        ServerContext serverContext = EULADialog.executeWithGuard(myProject, () -> vcs.getServerContext(true));
        if (serverContext == null){
            ourLogger.warn("EULA not accepted");
            return false;
        }

        List<PendingChange> pendingChanges = tfvcClient.getStatusForFiles(
                currentProject,
                serverContext,
                Collections.singletonList(virtualFile.getPath()));
        if (pendingChanges == null) {
            ourLogger.warn("EULA not accepted");
            return false;
        }

        if (virtualFile.isDirectory()) {
            return deleteDirectory(tfvcClient, currentProject, serverContext, virtualFile, pendingChanges);
        }

        // if 0 pending changes then just delete the file and return
        if (pendingChanges.isEmpty()) {
            ourLogger.info("No changes to file so deleting though TFVC");
            TfvcDeleteResult operationResult = tfvcClient.deleteFilesRecursively(
                    currentProject,
                    serverContext,
                    Collections.singletonList(TfsFileUtil.createLocalPath(virtualFile)));
            operationResult.throwIfErrorMessagesAreNotEmpty();

            long time = System.nanoTime() - startTime;
            ourLogger.trace("Delete command finished in " + time / 1_000_000_000.0 + "s");

            // There's a possibility that the path in question was explicitly ignored using .tfignore. In such case,
            // TFVC client will report that the file wasn't found and won't do anything with it. If this happened, then
            // we'll delegate the operation to IDEA (i.e. return false).
            List<TfsPath> notFoundPaths = operationResult.getNotFoundPaths();
            return notFoundPaths.isEmpty();
        }

        // start with assuming you don't need to revert but look at the pending changes to see if that's incorrect
        final AtomicBoolean revert = new AtomicBoolean(false);
        // assume false until we know we need to delete from TFVC
        final AtomicBoolean success = new AtomicBoolean(false);
        final AtomicBoolean isUndelete = new AtomicBoolean(false);
        final AtomicBoolean isRenamed = new AtomicBoolean(false);
        for (final PendingChange pendingChange : pendingChanges) {
            StatusProvider.visitByStatus(new StatusVisitor() {
                public void scheduledForAddition(final @NotNull FilePath localPath,
                                                 final boolean localItemExists,
                                                 final @NotNull ServerStatus serverStatus) {
                    // revert the file and then let the IDE delete it
                    revert.set(true);
                    success.set(false);
                }

                public void unversioned(final @NotNull FilePath localPath,
                                        final boolean localItemExists,
                                        final @NotNull ServerStatus serverStatus) {
                    // only do something if it's an unversioned delete, the IDE will take care of it otherwise
                    if (pendingChange.getChangeTypes().contains(ServerStatusType.DELETE)) {
                        revert.set(true);
                        success.set(true);
                    }
                }

                public void scheduledForDeletion(final @NotNull FilePath localPath,
                                                 final boolean localItemExists,
                                                 final @NotNull ServerStatus serverStatus) {
                    // already deleted on server so let IDE take care of it
                    success.set(false);
                }

                public void checkedOutForEdit(final @NotNull FilePath localPath,
                                              final boolean localItemExists,
                                              final @NotNull ServerStatus serverStatus) {
                    // revert it and then delete it
                    revert.set(true);
                    success.set(true);
                }

                @Override
                public void locked(@NotNull FilePath localPath, boolean localItemExists, @NotNull ServerStatus serverStatus) {
                    // nothing to do if it's locked
                    success.set(false);
                }

                public void renamed(final @NotNull FilePath localPath, final boolean localItemExists, final @NotNull ServerStatus serverStatus) {
                    // revert it and then delete it
                    revert.set(true);
                    success.set(true);
                    isRenamed.set(true);
                }

                public void renamedCheckedOut(final @NotNull FilePath localPath,
                                              final boolean localItemExists,
                                              final @NotNull ServerStatus serverStatus) {
                    // revert it and then delete it
                    revert.set(true);
                    success.set(true);
                    isRenamed.set(true);
                }

                public void undeleted(final @NotNull FilePath localPath,
                                      final boolean localItemExists,
                                      final @NotNull ServerStatus serverStatus) {
                    // revert it and it will be deleted
                    revert.set(true);
                    isUndelete.set(true);
                }
            }, pendingChange);
        }

        if (revert.get()) {
            TfsPath filePath = TfsFileUtil.createLocalPath(virtualFile);
            tfvcClient.undoLocalChanges(currentProject, serverContext, Collections.singletonList(filePath));
        }

        if (success.get() && !isUndelete.get()) {
            ourLogger.info("Deleting file with TFVC after undoing pending changes");
            // PendingChanges will always have at least 1 element or else we wouldn't have gotten this far
            PendingChange pendingChange = pendingChanges.get(0);
            // Undoing a rename returns the file to its old place, so that's where it has to be deleted.
            TfsPath itemToDelete = isRenamed.get() && StringUtils.isNotEmpty(pendingChange.getSourceItem())
                    ? new TfsServerPath(pendingChange.getWorkspace(), pendingChange.getSourceItem())
                    : TfsFileUtil.createLocalPath(pendingChange.getLocalItem());
            TfvcDeleteResult operationResult = tfvcClient.deleteFilesRecursively(
                    currentProject,
                    serverContext,
                    Collections.singletonList(itemToDelete));
            operationResult.throwIfErrorMessagesAreNotEmpty();
            operationResult.throwIfNotFoundPathsAreNotEmpty();
        }
        ourLogger.info("File was deleted using TFVC: " + success.get());

        long time = System.nanoTime() - startTime;
        ourLogger.trace("Delete command finished in " + time / 1_000_000_000.0 + "s");

        return success.get();
    }

    /**
     * Deletes a directory with everything inside of it.
     * <p>
     * TFVC refuses to delete a directory which has pending changes inside, so they are undone first. It also never
     * deletes the files it doesn't manage (new and ignored ones): these are left to the IDE.
     *
     * @return whether nothing is left on the disk for the IDE to delete.
     */
    private static boolean deleteDirectory(
            final TfvcClient client,
            final Project project,
            final ServerContext serverContext,
            final VirtualFile directory,
            final List<PendingChange> pendingChanges) throws IOException {
        final TfsLocalPath directoryPath = TfsFileUtil.createLocalPath(directory);
        final List<TfsPath> itemsToUndo = new ArrayList<>();
        final List<TfsPath> movedItems = new ArrayList<>();
        boolean isDirectoryRenamed = false;
        for (final PendingChange change : pendingChanges) {
            final List<ServerStatusType> types = change.getChangeTypes();
            if (change.isCandidate() || types.equals(Collections.singletonList(ServerStatusType.DELETE))) {
                continue; // nothing to undo: TFVC doesn't know about the change yet, or the item is already deleted
            }

            final TfsLocalPath localPath = TfsFileUtil.createLocalPath(change.getLocalItem());
            itemsToUndo.add(localPath);
            if (types.contains(ServerStatusType.RENAME) && StringUtils.isNotEmpty(change.getSourceItem())) {
                // undo returns the item to its old place, so that's where it has to be deleted
                movedItems.add(new TfsServerPath(change.getWorkspace(), change.getSourceItem()));
                isDirectoryRenamed |= localPath.equals(directoryPath);
            }
        }

        if (!itemsToUndo.isEmpty()) {
            ourLogger.info("Undoing {} changes in the directory to be deleted", itemsToUndo.size());
            client.undoLocalChanges(project, serverContext, itemsToUndo);
        }

        final List<TfsPath> movedRoots = TfsFileUtil.withoutNestedItems(movedItems);
        if (!movedRoots.isEmpty()) {
            client.deleteFilesRecursively(project, serverContext, movedRoots).throwIfErrorMessagesAreNotEmpty();
        }

        if (!isDirectoryRenamed) {
            // A directory unknown to TFVC isn't an error: it may be new or ignored.
            client.deleteFilesRecursively(project, serverContext, Collections.singletonList(directoryPath))
                    .throwIfErrorMessagesAreNotEmpty();
        }

        return !Files.exists(Paths.get(directory.getPath()), LinkOption.NOFOLLOW_LINKS);
    }

    @Override
    public boolean move(final VirtualFile virtualFile, final VirtualFile toDirectory) throws IOException {
        ourLogger.info(String.format("Moving file %s to %s", virtualFile.getPath(), toDirectory.getPath()));
        return renameOrMove(virtualFile, Path.combine(toDirectory.getPath(), virtualFile.getName()));
    }

    // Note on the copy/copyFile pair: on 2026.1 the platform calls the (abstract) copy method, on 2026.2+ it calls
    // copyFile whose default implementation delegates to the removed copy and throws. Both are implemented here so the
    // plugin behaves identically ("copying is not intercepted") on every supported platform version; copyFile
    // intentionally has no @Override, as the method does not exist in the 2026.1 interface we compile against.
    @Nullable
    @Override
    public File copy(final VirtualFile file, final VirtualFile toDir, final String copyName) {
        return null;
    }

    public boolean copyFile(@NotNull final VirtualFile file, @NotNull final VirtualFile toDir, @NotNull final String copyName) {
        return false;
    }

    @Override
    public boolean rename(final VirtualFile virtualFile, final String s) throws IOException {
        ourLogger.info(String.format("Renaming file %s to %s", virtualFile.getName(), s));
        return renameOrMove(virtualFile, Path.combine(virtualFile.getParent().getPath(), s));
    }

    // Required by the interface until the 2026.1 support baseline is dropped; became a deprecated default in 2026.2.
    @Override
    public void afterDone(final ThrowableConsumer<? super LocalFileOperationsHandler, ? extends IOException> throwableConsumer) {
        // nothing to do
    }

    /**
     * The point of this method is to perform undo operation in TFS to restore the file on disk in case we're in middle
     * of the IDE undo action.
     *
     * @param dir  the directory in which the file is being created.
     * @param name the name of the new file.
     * @return true if the handler has performed the file creation, false if the creation needs to be performed through
     * standard core logic.
     */
    @Override
    public boolean createFile(@NotNull final VirtualFile dir, @NotNull final String name) throws IOException {
        if (!UndoManager.getInstance(myProject).isUndoInProgress())
            return false;

        TFSVcs vcs = VcsHelper.getTFSVcsByPath(dir);
        if (vcs == null)
            return false;

        try {
            return undoDeletion(vcs, dir, name);
        } catch (RuntimeException e) {
            throw toIOException("Couldn't restore \"" + name + "\" in TFVC", e);
        }
    }

    private boolean undoDeletion(final TFSVcs vcs, final VirtualFile dir, final String name) {
        TfvcClient client = TfvcClient.getInstance();
        ServerContext serverContext = vcs.getServerContext(true);

        String path = Paths.get(dir.getPath(), name).toString();
        List<PendingChange> changes = getPendingChanges(client, serverContext, path);

        AtomicBoolean performUndo = new AtomicBoolean(false);
        for (PendingChange change : changes) {
            StatusProvider.visitByStatus(new StatusProvider.StatusAdapter() {
                @Override
                public void scheduledForDeletion(
                        @NotNull FilePath localPath,
                        boolean localItemExists,
                        @NotNull ServerStatus serverStatus) {
                    ourLogger.info(
                            "File \"{}\" is scheduled for delete: undo operation will be performed via TFVC",
                            path);
                    performUndo.set(true);
                }
            }, change);
        }

        if (performUndo.get()) {
            TfsPath filePath = TfsFileUtil.createLocalPath(path);
            List<TfsLocalPath> undone = client.undoLocalChanges(
                    myProject,
                    serverContext,
                    Collections.singletonList(filePath));
            ourLogger.info("Undone {} items", undone.size());
            return true;
        }

        return false;
    }

    /**
     * @throws ToolEulaNotAcceptedException if there's no status until the user accepts the license agreement of the
     *                                      client: the file operations are done on the UI thread, so they can't wait.
     */
    @NotNull
    private List<PendingChange> getPendingChanges(
            final TfvcClient client,
            final ServerContext serverContext,
            final String path) {
        final List<PendingChange> changes = client.getStatusForFiles(
                myProject,
                serverContext,
                Collections.singletonList(path));
        if (changes == null) {
            throw new ToolEulaNotAcceptedException(LicenseKind.CommandLineClient);
        }

        return changes;
    }

    @Override
    public boolean createDirectory(@NotNull final VirtualFile dir, @NotNull final String name) {
        return false;
    }

    /**
     * Move and rename logic the same
     *
     * @return whether the item was renamed by the VCS.
     */
    private boolean renameOrMove(final VirtualFile oldFile, final String newPath) throws IOException {
        final TFSVcs vcs = VcsHelper.getTFSVcsByPath(oldFile);
        // no TFSVcs so not a TFVC project so do nothing
        if (vcs == null) {
            ourLogger.info("Not a TFVC project so not doing a TFVC rename/move");
            return false;
        }

        boolean isDirectory = oldFile.isDirectory();
        LocalFilePath oldFilePath = new LocalFilePath(oldFile.getPath(), isDirectory);
        if (TFVCUtil.isInvalidTFVCPath(vcs, oldFilePath)) {
            ourLogger.warn("Invalid old TFVC path, ignore rename or move: {}", oldFilePath);
            return false;
        }

        LocalFilePath newFilePath = new LocalFilePath(newPath, isDirectory);
        if (TFVCUtil.isInvalidTFVCPath(vcs, newFilePath)) {
            ourLogger.warn("Invalid new TFVC path, ignore rename or move: {}", newFilePath);
            return false;
        }

        final String oldPath = oldFile.getPath();
        try {
            TfvcClient client = TfvcClient.getInstance();
            ServerContext serverContext = vcs.getServerContext(true);

            // a single file may have 0, 1, or 2 pending changes to it
            // 0 - file has not been touched in the local workspace
            // 1 - file has versioned OR unversioned changes
            // 2 - file has versioned AND unversioned changes (rare but can happen)
            List<PendingChange> pendingChanges = getPendingChanges(client, serverContext, oldPath);

            if (isDirectory) {
                return renameDirectory(client, serverContext, Paths.get(oldPath), Paths.get(newPath), pendingChanges);
            }

            // ** Rename logic **
            // If 1 change and it's a candidate add that means it's a new unversioned file so rename through the file system
            // Anything else can be renamed
            // Deleted files should not be at this point since IDE disables rename option for them
            if (pendingChanges.size() == 1 && pendingChanges.get(0).isCandidate() && pendingChanges.get(0).getChangeTypes().contains(ServerStatusType.ADD)) {
                ourLogger.info("Renaming unversioned file through file system");
                return false;
            }

            ourLogger.info("Renaming file through TFVC");
            return renameInTfvc(
                    client,
                    serverContext,
                    Collections.singletonMap(Paths.get(oldPath), Paths.get(newPath)));
        } catch (RuntimeException e) {
            throw toIOException("Couldn't rename \"" + oldPath + "\" to \"" + newPath + "\" in TFVC", e);
        }
    }

    /**
     * @param paths the old paths mapped to the new ones.
     * @return whether anything has been renamed; {@code false} means that TFVC doesn't manage these items, e.g. because
     * they are ignored.
     */
    private boolean renameInTfvc(
            final TfvcClient client,
            final ServerContext serverContext,
            final Map<java.nio.file.Path, java.nio.file.Path> paths) throws IOException {
        final TfvcRenameResult result = client.renameFiles(myProject, serverContext, paths);
        final String errors = String.join("\n", result.getErrorMessages());
        if (!errors.isEmpty()) {
            ourLogger.warn("Errors while renaming: {}", errors);
        }

        if (result.isRenamed()) {
            return true;
        }

        if (result.isSourceNotFound()) {
            ourLogger.info("Not under version control: {}", paths.keySet());
            return false;
        }

        throw new IOException("TFVC couldn't rename the item" + (errors.isEmpty() ? "." : ": " + errors));
    }

    /**
     * Renames a directory with everything inside of it. The status of a directory lists the changes of the files in it,
     * and it is empty for unchanged and for ignored files, so only TFVC itself can tell whether it knows the directory.
     */
    private boolean renameDirectory(
            final TfvcClient client,
            final ServerContext serverContext,
            final java.nio.file.Path oldPath,
            final java.nio.file.Path newPath,
            final List<PendingChange> pendingChanges) throws IOException {
        ourLogger.info("Renaming directory through TFVC");
        if (!renameInTfvc(client, serverContext, Collections.singletonMap(oldPath, newPath))) {
            // The directory is new for TFVC, but some files in it may be already scheduled for addition.
            final Map<java.nio.file.Path, java.nio.file.Path> changedItems = new LinkedHashMap<>();
            for (final java.nio.file.Path item : getRootsOfVersionedChanges(oldPath, pendingChanges)) {
                changedItems.put(item, newPath.resolve(oldPath.relativize(item)));
            }

            if (changedItems.isEmpty() || !renameInTfvc(client, serverContext, changedItems)) {
                return false;
            }
        }

        // TFVC moves only the files it manages, while for the IDE the whole directory is renamed.
        moveRemainingFiles(oldPath, newPath);
        return true;
    }

    private static List<java.nio.file.Path> getRootsOfVersionedChanges(
            final java.nio.file.Path directory,
            final List<PendingChange> pendingChanges) {
        final List<java.nio.file.Path> items = pendingChanges.stream()
                .filter(change -> !change.isCandidate() && !change.getChangeTypes().contains(ServerStatusType.DELETE))
                .map(change -> Paths.get(change.getLocalItem()))
                .filter(item -> item.startsWith(directory))
                .collect(Collectors.toList());
        return items.stream()
                .filter(item -> items.stream().noneMatch(
                        parent -> !item.equals(parent) && item.startsWith(parent)))
                .collect(Collectors.toList());
    }

    /**
     * Moves everything left in the old directory to the new one. Never overwrites a file, and never fails: at this point
     * the rename is already done, and the files which cannot be moved are safe where they are.
     */
    private static void moveRemainingFiles(final java.nio.file.Path from, final java.nio.file.Path to) {
        if (!Files.isDirectory(from, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }

        try {
            Files.createDirectories(to);
            if (Files.isSameFile(from, to)) {
                // The new name differs only by its case, and the file system is not case-sensitive.
                Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
                return;
            }

            final List<java.nio.file.Path> children;
            try (Stream<java.nio.file.Path> stream = Files.list(from)) {
                children = stream.collect(Collectors.toList());
            }

            for (final java.nio.file.Path child : children) {
                final java.nio.file.Path target = to.resolve(child.getFileName());
                if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    Files.move(child, target);
                } else if (Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)
                        && Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
                    moveRemainingFiles(child, target);
                } else {
                    ourLogger.warn("Not moved, since the target already exists: {}", child);
                }
            }

            try (Stream<java.nio.file.Path> stream = Files.list(from)) {
                if (stream.findAny().isPresent()) {
                    return;
                }
            }
            Files.delete(from);
        } catch (IOException e) {
            ourLogger.warn("Couldn't move the files not managed by TFVC from \"" + from + "\" to \"" + to + "\"", e);
        }
    }

    /**
     * The IDE shows an {@link IOException} to the user as the reason of a failed operation, and any other exception as
     * an internal error.
     */
    private static IOException toIOException(final String message, final RuntimeException e) {
        if (e instanceof ControlFlowException) {
            throw e;
        }

        ourLogger.warn(message, e);
        return new IOException(message + ": " + LocalizationServiceImpl.getInstance().getExceptionMessage(e), e);
    }
}
