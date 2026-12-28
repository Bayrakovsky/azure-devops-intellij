// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.ui.settings;

import com.microsoft.alm.plugin.external.commands.ToolEulaNotAcceptedException;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class LicenseRequestsTest extends IdeaAbstractTest {
    private final ExecutorService uiThread = Executors.newSingleThreadExecutor();
    private final Set<LicenseKind> acceptedLicenses = Collections.synchronizedSet(EnumSet.noneOf(LicenseKind.class));
    private final List<LicenseKind> shownLicenses = Collections.synchronizedList(new ArrayList<>());

    private volatile boolean isWaitingAllowed = true;
    private volatile Supplier<Boolean> userAnswer = () -> true;

    private final LicenseRequests requests = new LicenseRequests(uiThread, () -> isWaitingAllowed, (license, project) -> {
        shownLicenses.add(license);
        boolean isAccepted = userAnswer.get();
        if (isAccepted) {
            acceptedLicenses.add(license);
        }
        return isAccepted;
    });

    @After
    public void stopUiThread() {
        uiThread.shutdownNow();
    }

    @Test
    public void operationIsRepeatedAfterAcceptance() {
        Assert.assertEquals("done", requests.execute(null, () -> operation(LicenseKind.TfsSdk)));
        Assert.assertEquals(Collections.singletonList(LicenseKind.TfsSdk), shownLicenses);
    }

    @Test
    public void eachClientHasItsOwnLicense() {
        requests.execute(null, () -> operation(LicenseKind.TfsSdk));
        Assert.assertEquals("done", requests.execute(null, () -> operation(LicenseKind.CommandLineClient)));
        Assert.assertEquals(Arrays.asList(LicenseKind.TfsSdk, LicenseKind.CommandLineClient), shownLicenses);
    }

    @Test
    public void licenseIsShownOnceWhenItIsDeclined() {
        userAnswer = () -> false;
        for (int i = 0; i < 3; i++) {
            Assert.assertThrows(
                    ToolEulaNotAcceptedException.class,
                    () -> requests.execute(null, () -> operation(LicenseKind.TfsSdk)));
        }
        Assert.assertEquals(Collections.singletonList(LicenseKind.TfsSdk), shownLicenses);
    }

    @Test
    public void licenseAcceptedLaterIsTakenIntoAccount() {
        userAnswer = () -> false;
        Assert.assertFalse(requests.ask(LicenseKind.TfsSdk, null));

        acceptedLicenses.add(LicenseKind.TfsSdk); // with an action
        Assert.assertEquals("done", requests.execute(null, () -> operation(LicenseKind.TfsSdk)));
    }

    /**
     * The reactive client requests the license itself and fails, and then the guard has to wait for the same answer.
     */
    @Test
    public void operationWaitsForTheLicenseWhichIsAlreadyOnTheScreen() throws Exception {
        CompletableFuture<Boolean> click = new CompletableFuture<>();
        userAnswer = click::join;
        CompletableFuture<String> result = CompletableFuture.supplyAsync(() -> requests.execute(null, () -> {
            if (!acceptedLicenses.contains(LicenseKind.TfsSdk)) {
                requests.request(LicenseKind.TfsSdk, null);
            }
            return operation(LicenseKind.TfsSdk);
        }));

        while (shownLicenses.isEmpty()) {
            Thread.sleep(10);
        }
        Assert.assertFalse(result.isDone());

        click.complete(true);
        Assert.assertEquals("done", result.get(10, TimeUnit.SECONDS));
        Assert.assertEquals(Collections.singletonList(LicenseKind.TfsSdk), shownLicenses);
    }

    @Test
    public void threadWithLockDoesNotWait() throws Exception {
        CompletableFuture<Boolean> click = new CompletableFuture<>();
        userAnswer = click::join;
        isWaitingAllowed = false;

        Assert.assertNull(requests.execute(null, () -> operation(LicenseKind.TfsSdk)));

        click.complete(true);
        uiThread.submit(() -> { }).get(10, TimeUnit.SECONDS);
        Assert.assertEquals("done", requests.execute(null, () -> operation(LicenseKind.TfsSdk)));
        Assert.assertEquals(Collections.singletonList(LicenseKind.TfsSdk), shownLicenses);
    }

    private String operation(LicenseKind license) {
        if (!acceptedLicenses.contains(license)) {
            throw new ToolEulaNotAcceptedException(license);
        }
        return "done";
    }
}
