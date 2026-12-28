// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.tfs

import com.microsoft.tfs.core.clients.versioncontrol.OwnershipState
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.ChangeType
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.ItemType
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.LockLevel
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.PendingChange
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.PendingSet
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.PendingSetType
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.WorkingFolder
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.WorkingFolderType
import com.microsoft.tfs.model.host.TfsLocalPath
import com.microsoft.tfs.model.host.TfsServerPath
import com.microsoft.tfs.model.host.TfsWorkspaceMapping
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class DataConversionTest {
    @Test
    fun mappedFolderShouldKeepItsLocalPath() {
        val folder = WorkingFolder("$/Project", "/work/Project", WorkingFolderType.MAP)

        assertEquals(
            TfsWorkspaceMapping(TfsLocalPath("/work/Project"), TfsServerPath("workspace", "$/Project"), false),
            toWorkspaceMapping("workspace", folder))
    }

    /** The SDK reports no local path for a cloaked folder: it must not make the whole workspace unreadable. */
    @Test
    fun cloakedFolderShouldHaveNoLocalPath() {
        val folder = WorkingFolder("$/Project/Archive", null, WorkingFolderType.CLOAK)

        assertEquals(
            TfsWorkspaceMapping(TfsLocalPath(""), TfsServerPath("workspace", "$/Project/Archive"), true),
            toWorkspaceMapping("workspace", folder))
    }

    /** An item can be left without a local path when its folder has been cloaked or unmapped after the change. */
    @Test
    fun changesOutsideOfTheMappedFoldersShouldBeSkipped() {
        val pendingSet = pendingSet(
            pendingChange("$/Project/mapped.txt", "/work/Project/mapped.txt"),
            pendingChange("$/Project/Archive/cloaked.txt", null))

        assertEquals(listOf("$/Project/mapped.txt"), toPendingChanges(pendingSet).map { it.serverItem })
    }

    private fun pendingChange(serverItem: String, localItem: String?) = PendingChange(
        serverItem,
        null,
        0,
        0,
        0,
        LockLevel.NONE,
        localItem,
        ItemType.FILE,
        1,
        Calendar.getInstance(),
        5,
        ChangeType.EDIT,
        null,
        null,
        0,
        1,
        null,
        false)

    private fun pendingSet(vararg changes: PendingChange) = PendingSet(
        "workspace",
        "owner",
        "owner",
        OwnershipState.OWNED_BY_AUTHORIZED_USER,
        "computer",
        PendingSetType.WORKSPACE,
        changes,
        null).also { set -> changes.forEach { it.setPendingSetOwner(set.ownerName) } }
}
