// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.tfs

import com.jetbrains.rd.util.error
import com.jetbrains.rd.util.info
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.onTermination
import com.jetbrains.rd.util.reactive.Property
import com.jetbrains.rd.util.warn
import com.microsoft.tfs.core.TFSTeamProjectCollection
import com.microsoft.tfs.core.clients.versioncontrol.*
import com.microsoft.tfs.core.clients.versioncontrol.events.NewPendingChangeListener
import com.microsoft.tfs.core.clients.versioncontrol.events.NonFatalErrorListener
import com.microsoft.tfs.core.clients.versioncontrol.events.PendingChangeEvent
import com.microsoft.tfs.core.clients.versioncontrol.events.UndonePendingChangeListener
import com.microsoft.tfs.core.clients.versioncontrol.exceptions.PathTooLongException
import com.microsoft.tfs.core.clients.versioncontrol.exceptions.ServerPathFormatException
import com.microsoft.tfs.core.clients.versioncontrol.path.LocalPath
import com.microsoft.tfs.core.clients.versioncontrol.path.ServerPath
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.*
import com.microsoft.tfs.core.clients.versioncontrol.specs.ItemSpec
import com.microsoft.tfs.core.clients.versioncontrol.workspacecache.WorkspaceInfo
import com.microsoft.tfs.core.config.persistence.DefaultPersistenceStoreProvider
import com.microsoft.tfs.core.httpclient.Credentials
import com.microsoft.tfs.core.httpclient.UsernamePasswordCredentials
import com.microsoft.tfs.model.host.*
import com.microsoft.tfs.sdk.*
import com.microsoft.tfs.watcher.ExternallyControlledPathWatcherFactory
import java.net.URI
import java.nio.file.Paths

class TfsClient(lifetime: Lifetime, serverUri: URI, credentials: Credentials) {
    companion object {
        private val logger = Logging.getLogger<TfsClient>()

        private fun tryLoadWorkspaceInfo(path: TfsLocalPath): WorkspaceInfo? {
            // The SDK rejects local paths longer than 259 characters on every OS, so such a path can never be mapped.
            val canonicalPathString =
                try {
                    path.toCanonicalPathString()
                } catch (e: PathTooLongException) {
                    logger.info { "Path too long to be under a TFVC workspace: \"$path\"." }
                    return null
                }

            val workstation = Workstation.getCurrent(DefaultPersistenceStoreProvider.INSTANCE)
            if (!workstation.isMapped(canonicalPathString)) {
                logger.info { "Path not mapped: \"$path\". Refreshing the cache." }
                workstation.reloadCache()
                if (!workstation.isMapped(canonicalPathString)) {
                    logger.info { "Path still not mapped: \"$path\"." }
                    return null
                }
            }

            return workstation.getLocalWorkspaceInfo(canonicalPathString)
        }

        private fun loadMappings(workspaceInfo: WorkspaceInfo, credentials: Credentials?): List<TfsWorkspaceMapping> {
            val serverUri = workspaceInfo.serverURI
            val workspaceName = workspaceInfo.name.orEmpty()
            if (serverUri == null) {
                logger.warn { "Server URI is null for workspace ${workspaceName}; no mappings will be available." }
                return emptyList()
            } else {
                val collection = TFSTeamProjectCollection(serverUri, credentials)
                try {
                    val workspace = workspaceInfo.getWorkspace(collection)
                    return workspace.folders?.map { toWorkspaceMapping(workspaceName, it) }.orEmpty()
                } finally {
                    collection.close()
                }
            }
        }

        fun getBasicWorkspaceInfo(path: TfsLocalPath): TfsWorkspaceInfo? {
            val workspaceInfo = tryLoadWorkspaceInfo(path) ?: return null
            val workspaceName = workspaceInfo.name.orEmpty()
            val serverUri = workspaceInfo.serverURI.toString()
            val mappings =
                try {
                    loadMappings(workspaceInfo, null)
                } catch (e: Throwable) {
                    logger.error("Cannot determine workspace mappings for workspace \"$path\".", e)
                    return TfsBasicWorkspaceInfo(serverUri, workspaceName)
                }

            return TfsDetailedWorkspaceInfo(mappings, serverUri, workspaceName)
        }

        fun getDetailedWorkspaceInfo(path: TfsLocalPath, credentials: TfsCredentials): TfsDetailedWorkspaceInfo? {
            val workspaceInfo = tryLoadWorkspaceInfo(path) ?: return null
            val mappings = loadMappings(
                workspaceInfo,
                UsernamePasswordCredentials(credentials.login, credentials.password.contents))

            return TfsDetailedWorkspaceInfo(
                mappings,
                workspaceInfo.serverURI?.toString().orEmpty(),
                workspaceInfo.name.orEmpty())
        }
    }

    val client: VersionControlClient
    private val pathWatcherFactory = ExternallyControlledPathWatcherFactory(lifetime)
    init {
        val collection = TFSTeamProjectCollection(serverUri, credentials)
        val versionControlClient =
            try {
                collection.versionControlClient // connects to the server
            } catch (e: Throwable) {
                collection.close()
                throw e
            }
        lifetime.onTermination { collection.close() }

        client = versionControlClient.also {
            it.pathWatcherFactory = pathWatcherFactory
            it.eventEngine.addNonFatalErrorListener { event ->
                logger.warn { event.message }
            }
        }
    }

    val workspaces = Property<List<Workspace>>(listOf())
    private fun getWorkspaceFor(path: TfsPath): Workspace? {
        try {
            for (workspace in workspaces.value) {
                if (workspace.isPathMapped(path)) {
                    return workspace
                }
            }

            return client.tryGetWorkspace(path)?.also {
                workspaces.value += it
            }
        } catch (ex: ServerPathFormatException) {
            logger.warn { "Path cannot be mapped to a TFVC server path: \"$path\" (${ex.message})" }
            return null
        }
    }

    /**
     * TFVC forbids some characters in server paths (e.g. ':'). A local file whose path contains such a character
     * (say, a directory literally named "C:" created on macOS or Linux) can never be part of a TFVC workspace,
     * and trying to translate its path throws [ServerPathFormatException] from inside the SDK, failing the whole
     * batch operation it was a part of. Filter such paths out up front.
     */
    private fun isTranslatableToServerPath(path: TfsPath): Boolean = when (path) {
        is TfsLocalPath -> try {
            val root = Paths.get(path.path).root?.toString() ?: "/"
            LocalPath.makeServer(path.path, root, ServerPath.ROOT)
            true
        } catch (ex: ServerPathFormatException) {
            logger.warn { "Skipping path that cannot be mapped to a TFVC server path: \"${path.path}\" (${ex.message})" }
            false
        } catch (ex: java.nio.file.InvalidPathException) {
            logger.warn { "Skipping invalid local path: \"${path.path}\" (${ex.message})" }
            false
        }
        else -> true
    }

    private fun enumeratePathsWithWorkspace(paths: Iterable<TfsPath>, action: (Workspace, List<TfsPath>) -> Unit) {
        for ((workspace, workspacePathList) in paths.filter(::isTranslatableToServerPath).groupBy(::getWorkspaceFor)) {
            if (workspace == null) {
                logger.warn { "Could not determine workspace for paths: " + paths.joinToString() }
                continue
            }

            action(workspace, workspacePathList)
        }
    }

    fun status(paths: List<TfsPath>): List<PendingSet> {
        val results = mutableListOf<PendingSet>()
        enumeratePathsWithWorkspace(paths) { workspace, workspacePaths ->
            val workspaceName = workspace.name
            val workspaceOwner = workspace.ownerName

            val itemSpecs = ItemSpec.fromStrings(
                workspacePaths.mapToArray { it.toCanonicalPathString() },
                RecursionType.FULL
            )
            val pendingSets = client.queryPendingSets(itemSpecs, false, workspaceName, workspaceOwner, true)
            results.addAll(pendingSets)
        }

        return results
    }

    private fun <TInfo>getLocalItemsInfo(
        paths: List<TfsLocalPath>,
        extended: Boolean,
        converter: (ExtendedItem) -> TInfo
    ): List<TInfo> {
        val infos = ArrayList<TInfo>(paths.size)
        enumeratePathsWithWorkspace(paths) { workspace, workspacePaths ->
            // Pass NONE to get lock info in extended mode.
            val downloadType = if (extended) GetItemsOptions.NONE else GetItemsOptions.LOCAL_ONLY
            val itemSpecs = workspacePaths.mapToArray { it.toCanonicalPathItemSpec(RecursionType.NONE) }
            val extendedItems = workspace.getExtendedItems(itemSpecs, DeletedState.ANY, ItemType.ANY, downloadType)
                .asSequence()
                .flatMap { it.asSequence() }

            for (extendedItem in extendedItems) {
                infos.add(converter(extendedItem))
            }
        }

        return infos
    }

    fun getLocalItemsInfo(paths: List<TfsLocalPath>): List<TfsLocalItemInfo> = getLocalItemsInfo(paths, false) {
        it.toLocalItemInfo()
    }

    fun getExtendedLocalItemsInfo(paths: List<TfsLocalPath>): List<TfsExtendedItemInfo> =
        getLocalItemsInfo(paths, true) {
            it.toExtendedItemInfo()
        }

    fun invalidatePaths(paths: List<TfsLocalPath>) {
        pathWatcherFactory.pathsInvalidated.fire(paths.map { Paths.get(it.path) })
    }

    private fun performLocalChanges(
        paths: List<TfsPath>,
        changeListener: NewPendingChangeListener,
        errorListener: NonFatalErrorListener,
        action: (Workspace, List<TfsPath>) -> Unit) {
        val eventEngine = client.eventEngine

        eventEngine.withNewPendingChangeListener(changeListener) {
            eventEngine.withNonFatalErrorListener(errorListener) {
                enumeratePathsWithWorkspace(paths) { workspace, workspacePaths ->
                    action(workspace, workspacePaths)
                }
            }
        }
    }

    /**
     * @throws TfvcOperationException if some of the files couldn't be added. The other ones are added anyway.
     */
    fun addFiles(paths: List<TfsLocalPath>): List<TfsLocalPath> {
        val addedEvents = mutableListOf<PendingChangeEvent>()
        val changeListener = NewPendingChangeListener { event ->
            if (event.pendingChange.changeType.contains(ChangeType.ADD)) {
                addedEvents.add(event)
            }
        }

        val errors = NonFatalErrorCollector()
        performLocalChanges(paths, changeListener, errors) { workspace, workspacePaths ->
            workspace.pendAdd(
                workspacePaths.mapToArray { it.toCanonicalPathString() },
                false,
                null,
                LockLevel.UNCHANGED,
                GetOptions.NONE,
                PendChangesOptions.APPLY_LOCAL_ITEM_EXCLUSIONS
            )
        }

        if (errors.messages.isNotEmpty()) {
            throw TfvcOperationException(errors.messages)
        }

        return addedEvents.map { TfsLocalPath(it.pendingChange.localItem) }
    }

    fun deletePathsRecursively(paths: List<TfsPath>): TfsDeleteResult {
        val deletedEvents = mutableListOf<PendingChangeEvent>()
        val changeListener = NewPendingChangeListener { event ->
            if (event.pendingChange.changeType.contains(ChangeType.DELETE)) {
                deletedEvents.add(event)
            }
        }

        val errors = NonFatalErrorCollector()
        performLocalChanges(paths, changeListener, errors) { workspace, workspacePaths ->
            workspace.pendDelete(
                workspacePaths.mapToArray { it.toCanonicalPathString() },
                RecursionType.FULL,
                LockLevel.UNCHANGED,
                GetOptions.NONE,
                PendChangesOptions.NONE
            )
        }

        // An item has no local path if its folder isn't mapped
        val deletedPaths = deletedEvents.mapNotNull { it.pendingChange.localItem }.map { TfsLocalPath(it) }
        return TfsDeleteResult(deletedPaths, errors.notFoundItems, errors.messages)
    }

    /**
     * @throws TfvcOperationException if some of the changes couldn't be undone. A path without changes isn't an error.
     */
    fun undoLocalChanges(paths: List<TfsPath>): List<TfsLocalPath> {
        val undonePaths = mutableListOf<TfsLocalPath>()
        val listener = UndonePendingChangeListener { event ->
            event.pendingChange.localItem?.let { undonePaths.add(TfsLocalPath(it)) }
        }
        val errors = NonFatalErrorCollector()
        client.eventEngine.withUndonePendingChangeListener(listener) {
            client.eventEngine.withNonFatalErrorListener(errors) {
                enumeratePathsWithWorkspace(paths) { workspace, workspacePaths ->
                    val count =
                        workspace.undo(workspacePaths.mapToArray { it.toCanonicalPathItemSpec(RecursionType.NONE) })
                    logger.info { "Undo result = $count" }
                }
            }
        }

        if (errors.messages.isNotEmpty()) {
            throw TfvcOperationException(errors.messages)
        }

        return undonePaths
    }

    fun checkoutFilesForEdit(paths: List<TfsLocalPath>, recursive: Boolean): TfvcCheckoutResult {
        val editedEvents = mutableListOf<PendingChangeEvent>()
        val changeListener = NewPendingChangeListener { event ->
            if (event.pendingChange.changeType.contains(ChangeType.EDIT)) {
                editedEvents.add(event)
            }
        }

        val errors = NonFatalErrorCollector()
        val recursionType = if (recursive) RecursionType.FULL else RecursionType.NONE
        performLocalChanges(paths, changeListener, errors) { workspace, workspacePaths ->
            workspace.pendEdit(
                workspacePaths.mapToArray { it.toCanonicalPathString() },
                recursionType,
                LockLevel.UNCHANGED,
                null,
                GetOptions.NONE,
                PendChangesOptions.NONE
            )
        }

        val editedPaths = editedEvents.map { TfsLocalPath(it.pendingChange.localItem) }
        return TfvcCheckoutResult(editedPaths, errors.notFoundItems.filterIsInstance<TfsLocalPath>(), errors.messages)
    }

    fun renameFiles(items: List<TfvcRenameItem>): TfvcRenameResult {
        var changedItems = 0
        val errors = NonFatalErrorCollector()
        val newPaths = items.associate { it.oldPath to it.newPath }
        client.eventEngine.withNonFatalErrorListener(errors) {
            enumeratePathsWithWorkspace(newPaths.keys) { workspace, oldPaths ->
                // A directory is counted together with everything versioned inside of it.
                changedItems += workspace.pendRename(
                    oldPaths.mapToArray { it.toCanonicalPathString() },
                    oldPaths.mapToArray { newPaths.getValue(it as TfsLocalPath).path },
                    LockLevel.UNCHANGED,
                    GetOptions.NONE,
                    true,
                    PendChangesOptions.NONE
                )
            }
        }
        logger.info { "pendRename result: $changedItems" }

        return TfvcRenameResult(
            isRenamed = changedItems > 0,
            // Paths outside of a workspace are skipped without any errors.
            isSourceNotFound = changedItems == 0 && errors.messages.isEmpty(),
            errorMessages = errors.messages
        )
    }
}
