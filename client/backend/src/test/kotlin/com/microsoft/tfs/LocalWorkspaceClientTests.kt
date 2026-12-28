// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.tfs

import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.ChangeType
import com.microsoft.tfs.model.host.TfsLocalPath
import com.microsoft.tfs.model.host.TfvcRenameItem
import com.microsoft.tfs.model.host.TfvcRenameResult
import com.microsoft.tfs.tests.TfsClientTestFixture
import com.microsoft.tfs.tests.cloneTestRepository
import com.microsoft.tfs.tests.createClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class LocalWorkspaceClientTests : TfsClientTestFixture() {

    override fun cloneRepository(): Path =
        cloneTestRepository()

    private fun renameItem(oldPath: Path, newPath: Path) =
        TfvcRenameItem(TfsLocalPath(oldPath.toString()), TfsLocalPath(newPath.toString()))

    @Test
    fun clientShouldAddFile() {
        val client = createClient(testLifetime)
        val newFilePath = workspacePath.resolve("new_readme.txt")
        newFilePath.toFile().writeText("test")
        val localPathList = listOf(TfsLocalPath(newFilePath.toString()))

        val result = client.addFiles(localPathList)
        val status = client.status(localPathList)

        assertEquals(localPathList, result)
        val change = status.single().pendingChanges.single()
        assertTrue(change.changeType.contains(ChangeType.ADD))
    }

    @Test
    fun clientShouldReturnDeletedPath() {
        val client = createClient(testLifetime)
        val filePath = workspacePath.resolve("readme.txt")
        assertTrue("Test file should exits", filePath.toFile().exists())
        val localPathList = listOf(TfsLocalPath(filePath.toString()))

        val result = client.deletePathsRecursively(localPathList)

        assertEquals(localPathList, result.deletedPaths)
        assertEquals(emptyList<TfsLocalPath>(), result.notFoundPaths)
        assertEquals(emptyList<String>(), result.errorMessages)
    }

    @Test
    fun clientShouldThrowExceptionWhenTryingToDeleteIgnoredItem() {
        val client = createClient(testLifetime)
        val filePath = workspacePath.resolve(".idea/libraries/something.xml")

        createTestFile(filePath)
        ignoreItem(workspacePath, ".idea")
        assertNoPendingChanges(client, filePath)

        val result = client.deletePathsRecursively(listOf(TfsLocalPath(filePath.toString())))
        assertEquals(emptyList<TfsLocalPath>(), result.deletedPaths)
        assertEquals(listOf(TfsLocalPath(filePath.toString())), result.notFoundPaths)
        assertEquals(emptyList<String>(), result.errorMessages)
    }

    @Test
    fun clientShouldBeAbleToRenameAFile() {
        val client = createClient(testLifetime)
        val oldPath = workspacePath.resolve("readme.txt")
        val newPath = workspacePath.resolve("donotreadme.txt")

        val result = client.renameFiles(listOf(renameItem(oldPath, newPath)))

        assertEquals(TfvcRenameResult(true, false, emptyList()), result)
    }

    @Test
    fun clientShouldBeAbleToRenameADirectoryWithFiles() {
        val client = createClient(testLifetime)
        val oldPath = workspacePath.resolve("directory")
        val newPath = workspacePath.resolve("renamedDirectory")
        createTestFile(oldPath.resolve("1.txt"))
        createTestFile(oldPath.resolve("2.txt"))
        client.addFiles(listOf("", "1.txt", "2.txt").map { TfsLocalPath(oldPath.resolve(it).toString()) })

        val result = client.renameFiles(listOf(renameItem(oldPath, newPath)))

        assertEquals(TfvcRenameResult(true, false, emptyList()), result)
        assertTrue(newPath.resolve("2.txt").toFile().exists())
    }

    @Test
    fun clientShouldBeAbleToRenameSeveralFilesAtOnce() {
        val client = createClient(testLifetime)
        val oldPaths = listOf("1.txt", "2.txt").map { workspacePath.resolve("new").resolve(it) }
        val newPaths = listOf("1.txt", "2.txt").map { workspacePath.resolve("renamed").resolve(it) }
        oldPaths.forEach(::createTestFile)
        client.addFiles(oldPaths.map { TfsLocalPath(it.toString()) })

        val result = client.renameFiles(oldPaths.zip(newPaths, ::renameItem))

        assertEquals(TfvcRenameResult(true, false, emptyList()), result)
        val changes = client.status(listOf(TfsLocalPath(workspacePath.resolve("renamed").toString())))
            .flatMap { it.pendingChanges.toList() }
        assertEquals(newPaths.map { it.toString() }.toSet(), changes.map { it.localItem }.toSet())
        assertTrue(changes.all { it.changeType.contains(ChangeType.ADD) })
    }

    @Test
    fun clientShouldNotRenameAnItemWhichIsNotUnderVersionControl() {
        val client = createClient(testLifetime)
        val oldPath = workspacePath.resolve("unversioned.txt")
        createTestFile(oldPath)

        val result = client.renameFiles(listOf(renameItem(oldPath, workspacePath.resolve("renamed.txt"))))

        assertEquals(TfvcRenameResult(false, true, emptyList()), result)
    }
}
