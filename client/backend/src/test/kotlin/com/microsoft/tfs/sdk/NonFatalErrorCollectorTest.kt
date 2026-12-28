// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.tfs.sdk

import com.microsoft.tfs.core.clients.versioncontrol.FailureCodes
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.Failure
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.SeverityType
import com.microsoft.tfs.model.host.TfsLocalPath
import com.microsoft.tfs.model.host.TfsPath
import com.microsoft.tfs.model.host.TfsServerPath
import org.junit.Assert.assertEquals
import org.junit.Test

class NonFatalErrorCollectorTest {
    private val collector = NonFatalErrorCollector()

    @Test
    fun missingItemsAreNotErrors() {
        report(FailureCodes.ITEM_NOT_FOUND_EXCEPTION, "/project/ignored.txt")
        report(FailureCodes.ITEM_NOT_CHECKED_OUT_EXCEPTION, "/project/unchanged.txt")

        assertEquals(
            listOf(TfsLocalPath("/project/ignored.txt"), TfsLocalPath("/project/unchanged.txt")),
            collector.notFoundItems)
        assertEquals(emptyList<String>(), collector.messages)
    }

    @Test
    fun missingServerItemIsReportedByItsServerPath() {
        report(FailureCodes.ITEM_NOT_FOUND_EXCEPTION, "\$/project/item.txt")

        assertEquals(listOf(TfsServerPath("workspace", "\$/project/item.txt")), collector.notFoundItems)
    }

    @Test
    fun failuresAreReportedWithTheirMessages() {
        report(FailureCodes.PENDING_CHILD_EXCEPTION, "/project/directory", "TF203069: There are pending changes.")

        assertEquals(emptyList<TfsPath>(), collector.notFoundItems)
        assertEquals(listOf("TF203069: There are pending changes."), collector.messages)
    }

    @Test
    fun exceptionsAreReportedToo() {
        collector.add(null, "The file is used by another process.", "workspace")

        assertEquals(listOf("The file is used by another process."), collector.messages)
    }

    private fun report(code: String, item: String, message: String = "message") {
        collector.add(Failure(message, code, SeverityType.ERROR, item), message, "workspace")
    }
}
