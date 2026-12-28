// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.actions;

import com.google.common.collect.ImmutableList;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.AbstractVcsHelper;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.LightVirtualFile;
import com.intellij.vcsUtil.VcsUtil;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.models.ItemInfo;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcClient;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.tfs.model.connector.TfvcCheckoutResult;
import org.jetbrains.annotations.NotNull;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.Silent.class)
public class CheckoutActionTest extends IdeaAbstractTest {
    private static final String LOCAL_ITEM = "/workspace/file.txt";

    @Mock
    private Project project;
    @Mock
    private AnActionEvent event;
    @Mock
    private TFSVcs vcs;
    @Mock
    private TfvcClient client;
    @Mock
    private ServerContext serverContext;
    @Mock
    private AbstractVcsHelper vcsHelper;
    @Mock
    private ProgressManager progressManager;
    @Mock
    private ProgressIndicator progressIndicator;

    @Mock
    private MockedStatic<ProgressManager> progressManagerStatic;
    @Mock
    private MockedStatic<VcsUtil> vcsUtilStatic;
    @Mock
    private MockedStatic<TFSVcs> vcsStatic;
    @Mock
    private MockedStatic<TfvcClient> clientStatic;
    @Mock
    private MockedStatic<AbstractVcsHelper> vcsHelperStatic;
    @Mock
    private MockedStatic<TfsFileUtil> fileUtilStatic;

    @Before
    public void setUp() {
        // Static mocks are bound to the thread of the test, so everything has to run on it
        progressManagerStatic.when(ProgressManager::getInstance).thenReturn(progressManager);
        when(progressManager.getProgressIndicator()).thenReturn(progressIndicator);
        when(progressManager.runProcessWithProgressSynchronously(any(Runnable.class), any(), anyBoolean(), any()))
                .thenAnswer(invocation -> {
                    invocation.<Runnable>getArgument(0).run();
                    return true;
                });

        when(event.getData(CommonDataKeys.PROJECT)).thenReturn(project);
        vcsUtilStatic.when(() -> VcsUtil.getVirtualFiles(event))
                .thenReturn(new VirtualFile[]{new LightVirtualFile("file.txt")});
        vcsUtilStatic.when(() -> VcsUtil.getFilePath(anyString(), anyBoolean())).thenCallRealMethod();
        vcsStatic.when(() -> TFSVcs.getInstance(project)).thenReturn(vcs);
        vcsStatic.when(() -> TFSVcs.convertToVcsException(any())).thenCallRealMethod();
        when(vcs.getServerContext(anyBoolean())).thenReturn(serverContext);
        clientStatic.when(TfvcClient::getInstance).thenReturn(client);
        vcsHelperStatic.when(() -> AbstractVcsHelper.getInstance(project)).thenReturn(vcsHelper);
        returnItems(new ItemInfo("$/Project/file.txt", LOCAL_ITEM, "1", "2", "edit", "file", null, null));
    }

    @Test
    public void checkedOutFilesAreRefreshed() {
        returnResult(new TfvcCheckoutResult(
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList()));

        new CheckoutAction().actionPerformed(event);

        ArgumentCaptor<FilePath[]> paths = ArgumentCaptor.forClass(FilePath[].class);
        fileUtilStatic.verify(() -> TfsFileUtil.refreshAndInvalidate(eq(project), paths.capture(), anyBoolean()));
        assertEquals(1, paths.getValue().length);
        assertEquals(LOCAL_ITEM, paths.getValue()[0].getPath());
        verify(vcsHelper, never()).showErrors(anyList(), anyString());
    }

    @Test
    public void reasonOfFailedCheckoutIsShown() {
        returnResult(new TfvcCheckoutResult(
                Collections.emptyList(), Collections.emptyList(), ImmutableList.of("TF1: The file is locked.")));

        new CheckoutAction().actionPerformed(event);

        assertTrue(getShownError().contains("TF1: The file is locked."));
    }

    @Test
    public void failureOfTheClientIsShown() {
        when(client.checkoutForEdit(any(), any(), any(), anyBoolean()))
                .thenThrow(new RuntimeException("The server is unavailable"));

        new CheckoutAction().actionPerformed(event);

        assertEquals("The server is unavailable", getShownError());
    }

    @Test
    public void unknownItemsAreReported() {
        returnItems();

        new CheckoutAction().actionPerformed(event);

        assertEquals(TfPluginBundle.message(TfPluginBundle.KEY_ACTIONS_TFVC_NO_ITEMS), getShownError());
        verify(client, never()).checkoutForEdit(any(), any(), any(), anyBoolean());
    }

    private void returnItems(ItemInfo... items) {
        doAnswer(invocation -> {
            Consumer<ItemInfo> consumer = invocation.getArgument(3);
            for (ItemInfo item : items) {
                consumer.accept(item);
            }
            return null;
        }).when(client).getLocalItemsInfo(any(), any(), any(), any());
    }

    private void returnResult(@NotNull TfvcCheckoutResult result) {
        when(client.checkoutForEdit(any(), any(), any(), anyBoolean())).thenReturn(result);
    }

    @SuppressWarnings("unchecked")
    private String getShownError() {
        ArgumentCaptor<List<VcsException>> errors = ArgumentCaptor.forClass(List.class);
        verify(vcsHelper).showErrors(errors.capture(), anyString());
        assertEquals(1, errors.getValue().size());
        return errors.getValue().get(0).getMessage();
    }
}
