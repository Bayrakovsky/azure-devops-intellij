// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.ui.settings;

import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.microsoft.alm.plugin.external.commands.ToolEulaNotAcceptedException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Asks the user to accept the license agreements of the TFVC clients. A license is shown once in an IDE session, and all
 * the operations which need it get the same answer.
 */
class LicenseRequests {
    private static final Logger logger = LoggerFactory.getLogger(LicenseRequests.class);

    private final Map<LicenseKind, CompletableFuture<Boolean>> answers = new ConcurrentHashMap<>();
    private final Executor uiThread;
    private final BooleanSupplier isWaitingAllowed;
    private final BiPredicate<LicenseKind, Project> dialog;

    /**
     * @param uiThread         runs an action on the UI thread later
     * @param isWaitingAllowed tells whether the current thread may wait for the UI thread
     * @param dialog           shows a license and returns true if the user accepts it
     */
    LicenseRequests(
            @NotNull Executor uiThread,
            @NotNull BooleanSupplier isWaitingAllowed,
            @NotNull BiPredicate<LicenseKind, Project> dialog) {
        this.uiThread = uiThread;
        this.isWaitingAllowed = isWaitingAllowed;
        this.dialog = dialog;
    }

    /**
     * Shows the license unless it was already shown. It doesn't wait for the answer, so any thread may call it.
     */
    @NotNull
    CompletableFuture<Boolean> request(@NotNull LicenseKind licenseKind, @Nullable Project project) {
        CompletableFuture<Boolean> newAnswer = new CompletableFuture<>();
        CompletableFuture<Boolean> answer = answers.putIfAbsent(licenseKind, newAnswer);
        if (answer != null) {
            return answer;
        }

        logger.info("License to accept: {}", licenseKind);
        uiThread.execute(() -> {
            boolean isAccepted = false;
            try {
                isAccepted = dialog.test(licenseKind, project == null || project.isDisposed() ? null : project);
            } finally {
                logger.info("License {} is accepted: {}", licenseKind, isAccepted);
                newAnswer.complete(isAccepted);
            }
        });
        return newAnswer;
    }

    /**
     * Shows the license unless it was already shown, and waits for the answer if the current thread may do it.
     *
     * @return true if the license is accepted, so it makes sense to repeat the operation
     */
    boolean ask(@NotNull LicenseKind licenseKind, @Nullable Project project) {
        CompletableFuture<Boolean> answer = request(licenseKind, project);
        return (answer.isDone() || isWaitingAllowed.getAsBoolean()) && waitFor(answer);
    }

    /**
     * Executes the activity, and repeats it if the user has to accept a license first.
     *
     * @return the result of the activity, or null if there's no license yet and the current thread may not wait for it
     * @throws ToolEulaNotAcceptedException if the user has declined the license
     */
    @Nullable <T> T execute(@Nullable Project project, @NotNull Supplier<T> activity) {
        try {
            return activity.get();
        } catch (ToolEulaNotAcceptedException e) {
            if (ask(e.getLicenseKind(), project)) {
                return activity.get();
            }
            if (isWaitingAllowed.getAsBoolean()) {
                throw e;
            }
            return null;
        }
    }

    private static boolean waitFor(CompletableFuture<Boolean> answer) {
        while (true) {
            ProgressManager.checkCanceled();
            try {
                return answer.get(100, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                // The user is still reading
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            } catch (ExecutionException e) {
                throw new IllegalStateException(e); // it's never completed exceptionally
            }
        }
    }
}
