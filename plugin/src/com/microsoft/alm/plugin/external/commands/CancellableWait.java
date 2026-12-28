// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Waits for a result under a progress window. This is not a part of {@link Command}, because the commands have to be usable
 * without the classes of the IDE.
 */
final class CancellableWait {
    private static final int CANCEL_CHECK_INTERVAL_MS = 200;

    private CancellableWait() {
    }

    /**
     * Returns the result of the future. The user can stop waiting if a modal progress window blocks the IDE.
     *
     * @param onCancel is called before the exception is thrown
     * @throws ProcessCanceledException if the user has cancelled the modal progress window
     */
    static <T> T get(final Future<T> future, final Runnable onCancel) throws InterruptedException, ExecutionException {
        final ProgressIndicator indicator = ProgressManager.getGlobalProgressIndicator();
        if (indicator == null || !indicator.isModal()) {
            return future.get();
        }

        while (true) {
            try {
                return future.get(CANCEL_CHECK_INTERVAL_MS, TimeUnit.MILLISECONDS);
            } catch (final TimeoutException e) {
                if (indicator.isCanceled()) {
                    onCancel.run();
                    throw new ProcessCanceledException();
                }
            }
        }
    }
}
