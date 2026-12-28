// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.tfs

import com.jetbrains.rd.framework.impl.RdSecureString
import com.jetbrains.rd.util.reactive.RdFault
import com.jetbrains.rd.util.threading.SingleThreadScheduler
import com.microsoft.tfs.connector.ReactiveClientConnection
import com.microsoft.tfs.model.connector.TfsCollection
import com.microsoft.tfs.model.connector.TfsCollectionDefinition
import com.microsoft.tfs.model.connector.TfsCredentials
import com.microsoft.tfs.model.connector.TfsLocalPath
import com.microsoft.tfs.tests.LifetimedTest
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Runs the backend against a server that rejects every request, and talks to it the way the plugin does.
 */
class UnavailableServerTest : LifetimedTest() {

    private val requestCount = AtomicInteger()
    private lateinit var server: HttpServer
    private lateinit var connection: ReactiveClientConnection

    override fun setUp() {
        super.setUp()
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange ->
                requestCount.incrementAndGet()
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
            }
            start()
        }

        val connectionLifetime = testLifetime.createNested()
        connection = ReactiveClientConnection(connectionLifetime, SingleThreadScheduler(connectionLifetime, "Test"))
        thread(isDaemon = true) { main(arrayOf(connection.port.toString())) }
        connection.startAsync().await()
    }

    override fun tearDown() {
        super.tearDown()
        server.stop(0)
    }

    @Test
    fun everyOperationReportsTheErrorInsteadOfWaitingForever() {
        val collection = openCollection()

        assertThrows(ExecutionException::class.java) { status(collection) }
            .let { assertTrue("Unexpected error: $it", it.cause is RdFault) }

        val requestsOfFirstOperation = requestCount.get()
        assertThrows(ExecutionException::class.java) { status(collection) }
        assertTrue("The second operation has to try again", requestCount.get() > requestsOfFirstOperation)
    }

    private fun openCollection(): TfsCollection {
        val uri = URI("http://${server.address.address.hostAddress}:${server.address.port}/tfs/DefaultCollection")
        val definition = TfsCollectionDefinition(uri, TfsCredentials("user", RdSecureString("password")))
        val collection = connection.getOrCreateCollectionAsync(definition).await()
        connection.waitForReadyAsync(collection).await()
        return collection
    }

    private fun status(collection: TfsCollection) =
        connection.getPendingChangesAsync(collection, listOf(TfsLocalPath("/workspace/file.txt"))).await()

    private fun <T> CompletionStage<T>.await(): T = toCompletableFuture().get(20, TimeUnit.SECONDS)
}
