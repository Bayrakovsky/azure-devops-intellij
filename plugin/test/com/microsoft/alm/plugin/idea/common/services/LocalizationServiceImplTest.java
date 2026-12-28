// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.services;

import com.jetbrains.rd.util.reactive.RdFault;
import com.microsoft.alm.plugin.exceptions.TeamServicesException;
import com.microsoft.alm.plugin.external.exceptions.ToolException;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import org.junit.Assert;
import org.junit.Test;

import java.util.concurrent.ExecutionException;

public class LocalizationServiceImplTest extends IdeaAbstractTest {

    @Test
    public void testGetLocalizedServerExceptionMessage() {
        LocalizationServiceImpl locService = new LocalizationServiceImpl();
        final Throwable t = new Throwable("Unknown key");
        final String message = locService.getExceptionMessage(t);
        Assert.assertEquals(message, "Unknown key");

        final TeamServicesException te = new TeamServicesException("KEY_VSO_AUTH_SESSION_EXPIRED", t);
        final String message1 = locService.getExceptionMessage(te);
        Assert.assertNotEquals(message1, "KEY_VSO_AUTH_SESSION_EXPIRED");
        Assert.assertEquals(message1, "Your previous Azure DevOps Services session has expired. Sign in again.");
    }

    @Test
    public void errorOfTheReactiveClientIsShownWithoutTechnicalDetails() {
        final RdFault fault = new RdFault(
                "com.microsoft.tfs.core.exceptions.TFSUnauthorizedException",
                "TF30063: You are not authorized to access the server.",
                "com.microsoft.tfs.core.exceptions.TFSUnauthorizedException: TF30063\n\tat a.b.C",
                null);

        // this is how the error gets to the callers of TfvcClient
        final Throwable error = new RuntimeException(new ExecutionException(fault));

        Assert.assertEquals(
                "TF30063: You are not authorized to access the server.",
                new LocalizationServiceImpl().getExceptionMessage(error));
    }

    @Test
    public void wrapperWithItsOwnMessageIsShownAsIs() {
        final Throwable error = new RuntimeException("Couldn't rename the file", new IllegalStateException("reason"));

        Assert.assertEquals("Couldn't rename the file", new LocalizationServiceImpl().getExceptionMessage(error));
    }

    @Test
    public void localizedExceptionIsFoundInsideOfWrappers() {
        final Throwable error = new RuntimeException(
                new ExecutionException(new ToolException(ToolException.KEY_TF_HOME_NOT_SET)));

        Assert.assertNotEquals(
                ToolException.KEY_TF_HOME_NOT_SET,
                new LocalizationServiceImpl().getExceptionMessage(error));
    }
}
