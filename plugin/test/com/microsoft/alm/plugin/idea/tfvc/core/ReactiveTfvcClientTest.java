// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.microsoft.alm.plugin.external.reactive.ReactiveTfvcClientHolder;
import com.microsoft.alm.plugin.external.reactive.ReactiveTfvcClientHost;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.tfs.model.connector.TfsWorkspaceInfo;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class ReactiveTfvcClientTest extends IdeaAbstractTest {
    private static final Path WORKSPACE = Paths.get("/workspace");

    @Mock
    private ReactiveTfvcClientHolder holder;

    @Mock
    private ReactiveTfvcClientHost host;

    @Mock
    private MockedStatic<ReactiveTfvcClientHolder> holderStatic;

    private final CompletableFuture<TfsWorkspaceInfo> answer = new CompletableFuture<>();

    @Before
    public void setUp() {
        holderStatic.when(ReactiveTfvcClientHolder::getInstance).thenReturn(holder);
        when(holder.getClient(any())).thenReturn(CompletableFuture.completedFuture(host));
        when(host.getBasicWorkspaceInfoAsync(WORKSPACE)).thenReturn(answer);
    }

    /** Unfinished requests are cancelled when the client process stops. */
    @Test
    public void stoppedProcessIsReportedInPlainWords() {
        answer.cancel(false);

        assertEquals(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CLIENT_STOPPED), getError());
    }

    @Test
    public void otherErrorsAreNotChanged() {
        answer.completeExceptionally(new IllegalStateException("The server is unavailable"));

        assertEquals("The server is unavailable", getError());
    }

    private static String getError() {
        RuntimeException error = assertThrows(
                RuntimeException.class, () -> new ReactiveTfvcClient().getBasicWorkspaceInfo(null, WORKSPACE));
        return TFSVcs.convertToVcsException(error).getMessage();
    }
}
