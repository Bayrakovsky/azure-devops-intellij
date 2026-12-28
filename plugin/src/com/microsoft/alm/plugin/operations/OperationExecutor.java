// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.operations;

import com.microsoft.alm.plugin.exceptions.TeamServicesException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class OperationExecutor {
    private static final Logger logger = LoggerFactory.getLogger(OperationExecutor.class);
    private static final int THREAD_RECOVERY_TIMEOUT_SECONDS = 5;
    // For now we are limiting ourselves to 5 threads (single threaded is way too slow)
    private static final int MAX_THREADS = 5;
    //timeout for each task
    private static final long TASK_TIMEOUT_SECONDS = 120L;

    // An operation waits for the tasks it submits, so the tasks need their own threads: with common threads a few
    // operations started together would take all of them and wait for tasks that cannot start.
    private final ThreadPoolExecutor operationExecutor = createExecutor();
    private final ThreadPoolExecutor taskExecutor = createExecutor();

    private static class Holder {
        public final static OperationExecutor INSTANCE = new OperationExecutor();
    }

    public static OperationExecutor getInstance() {
        return Holder.INSTANCE;
    }

    private static ThreadPoolExecutor createExecutor() {
        final ThreadPoolExecutor executor = new ThreadPoolExecutor(MAX_THREADS, MAX_THREADS,
                THREAD_RECOVERY_TIMEOUT_SECONDS, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public UUID executeAsync(final Operation operation, final Operation.Inputs inputs) {
        execute(operation, inputs);
        return operation.getId();
    }

    private void execute(final Operation operation, final Operation.Inputs inputs) {
        operationExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    operation.doWork(inputs);
                } catch (Throwable t) {
                    logger.warn("Operation failed", t);
                    if (!operation.isFinished()) {
                        operation.terminate(t);
                    }
                }
            }
        });
    }

    public Future submitOperationTask(Runnable task) {
        return taskExecutor.submit(task);
    }

    public void wait(List<Future> futures) {
        //TODO: can we call get on the futures in parallel. If there are multiple ones that timeout, overall timeout might be long
        Throwable t = null;
        for (Future f : futures) {
            try {
                f.get(TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                t = e;
                logger.warn("wait: InterruptedException", e);
            } catch (TimeoutException te) {
                t = te;
                logger.warn("wait: TimeoutException", te);
            } catch (ExecutionException ee) {
                logger.warn("wait: ExecutionException", ee);
                t = ee;
            }
        }

        if (t != null) {
            throw new TeamServicesException(TeamServicesException.KEY_OPERATION_ERRORS, t);
        }
    }

    public void shutdown() {
        operationExecutor.shutdown();
        taskExecutor.shutdown();
    }
}
