// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.project.Project;
import com.intellij.testFramework.LightVirtualFile;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class TFSFileListenerTest extends IdeaAbstractTest {
    @Mock
    private Project project;

    @Mock
    private TFSVcs vcs;

    @Mock
    private ServerContext serverContext;

    @Mock
    private TfvcClient client;

    @Mock
    private MockedStatic<TFSVcs> vcsStatic;

    @Mock
    private MockedStatic<TfvcClient> clientStatic;

    @Before
    public void setUp() {
        vcsStatic.when(() -> TFSVcs.getInstance(project)).thenReturn(vcs);
        when(vcs.getServerContext(true)).thenReturn(serverContext);
        clientStatic.when(TfvcClient::getInstance).thenReturn(client);
    }

    @Test
    public void statusOfNewFiles() {
        final List<PendingChange> changes = Collections.emptyList();
        when(client.getStatusForFiles(any(), any(), any())).thenReturn(changes);

        assertSame(changes, getPendingChanges());
    }

    @Test
    public void newFilesAreCreatedEvenIfTheClientFails() {
        when(client.getStatusForFiles(any(), any(), any())).thenThrow(new RuntimeException("The server is unavailable"));

        assertNull(getPendingChanges());
    }

    @Test
    public void cancellationIsNotAnError() {
        when(client.getStatusForFiles(any(), any(), any())).thenThrow(new ProcessCanceledException());

        assertThrows(ProcessCanceledException.class, this::getPendingChanges);
    }

    private List<PendingChange> getPendingChanges() {
        return TFSFileListener.getPendingChanges(project, Collections.singletonList(new LightVirtualFile("file.txt")));
    }
}
