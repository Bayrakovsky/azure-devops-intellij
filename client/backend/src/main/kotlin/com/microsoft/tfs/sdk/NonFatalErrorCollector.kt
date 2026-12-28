// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.tfs.sdk

import com.microsoft.tfs.core.clients.versioncontrol.FailureCodes
import com.microsoft.tfs.core.clients.versioncontrol.events.NonFatalErrorEvent
import com.microsoft.tfs.core.clients.versioncontrol.events.NonFatalErrorListener
import com.microsoft.tfs.core.clients.versioncontrol.soapextensions.Failure
import com.microsoft.tfs.model.host.TfsLocalPath
import com.microsoft.tfs.model.host.TfsPath
import com.microsoft.tfs.model.host.TfsServerPath

/**
 * The SDK reports most of the problems through its event engine instead of throwing an exception. This class collects
 * them to be returned to the user.
 */
class NonFatalErrorCollector : NonFatalErrorListener {
    /** Items which aren't under version control, or have no pending changes. */
    val notFoundItems = mutableListOf<TfsPath>()
    val messages = mutableListOf<String>()

    override fun onNonFatalError(event: NonFatalErrorEvent) =
        add(event.failure, event.message ?: event.throwable?.toString().orEmpty(), event.workspace?.name.orEmpty())

    internal fun add(failure: Failure?, message: String, workspaceName: String) {
        when (failure?.code) {
            FailureCodes.ITEM_NOT_FOUND_EXCEPTION, FailureCodes.ITEM_NOT_CHECKED_OUT_EXCEPTION ->
                notFoundItems.add(
                    failure.localItem?.let(::TfsLocalPath) ?: TfsServerPath(workspaceName, failure.serverItem.orEmpty()))
            else -> messages.add(message)
        }
    }
}

class TfvcOperationException(messages: List<String>) : Exception(messages.joinToString("\n"))
