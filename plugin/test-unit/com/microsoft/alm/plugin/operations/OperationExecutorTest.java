// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.operations;

import org.junit.After;
import org.junit.Test;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertTrue;

public class OperationExecutorTest {
    private static final int THREADS = 5;

    private final OperationExecutor executor = new OperationExecutor();

    @After
    public void tearDown() {
        executor.shutdown();
    }

    /** An operation waits for the tasks it has submitted, so the operations must not take all threads from the tasks. */
    @Test
    public void tasksRunWhileAllOperationThreadsAreBusy() throws InterruptedException {
        final CountDownLatch busy = new CountDownLatch(THREADS);
        final CountDownLatch finished = new CountDownLatch(THREADS);
        for (int i = 0; i < THREADS; i++) {
            executor.executeAsync(new TestOperation(() -> {
                busy.countDown();
                await(busy);
                executor.wait(Collections.singletonList(executor.submitOperationTask(finished::countDown)));
            }), null);
        }

        assertTrue("The operations wait for tasks that cannot start", finished.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void operationsAreNeverRejected() throws InterruptedException {
        final int count = 200;
        final CountDownLatch start = new CountDownLatch(1);
        final CountDownLatch finished = new CountDownLatch(count);
        for (int i = 0; i < count; i++) {
            executor.executeAsync(new TestOperation(() -> {
                await(start);
                finished.countDown();
            }), null);
        }
        start.countDown();

        assertTrue(finished.await(5, TimeUnit.SECONDS));
    }

    private static void await(final CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static class TestOperation extends Operation {
        private final Runnable work;

        private TestOperation(final Runnable work) {
            this.work = work;
        }

        @Override
        public void doWork(final Inputs inputs) {
            work.run();
        }
    }
}
