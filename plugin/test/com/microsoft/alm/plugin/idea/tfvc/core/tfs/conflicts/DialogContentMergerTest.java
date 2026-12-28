// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core.tfs.conflicts;

import com.intellij.diff.DiffManager;
import com.intellij.diff.DiffRequestFactory;
import com.intellij.diff.merge.MergeRequest;
import com.intellij.diff.merge.MergeResult;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.util.Consumer;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.exceptions.MergeFailedException;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ContentTriplet;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class DialogContentMergerTest extends IdeaAbstractTest {
    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Mock
    private Project project;
    @Mock
    private VirtualFile file;
    @Mock
    private Document document;
    @Mock
    private MergeRequest request;
    @Mock
    private DiffManager diffManager;
    @Mock
    private DiffRequestFactory requestFactory;
    @Mock
    private FileDocumentManager documentManager;
    @Mock
    private MockedStatic<DiffManager> diffManagerStatic;
    @Mock
    private MockedStatic<DiffRequestFactory> requestFactoryStatic;
    @Mock
    private MockedStatic<FileDocumentManager> documentManagerStatic;
    @Captor
    private ArgumentCaptor<Consumer<MergeResult>> callback;

    @Before
    public void setUp() throws Exception {
        diffManagerStatic.when(DiffManager::getInstance).thenReturn(diffManager);
        requestFactoryStatic.when(DiffRequestFactory::getInstance).thenReturn(requestFactory);
        documentManagerStatic.when(FileDocumentManager::getInstance).thenReturn(documentManager);
        when(file.getPath()).thenReturn(temporaryFolder.newFile("file.txt").getPath());
        lenient().when(file.getPresentableUrl()).thenReturn("file.txt");
        lenient().when(documentManager.getDocument(file)).thenReturn(document);
        lenient().when(requestFactory.createMergeRequest(eq(project), any(), eq(document), anyList(), any(), anyList(), callback.capture()))
                .thenReturn(request);
    }

    @Test
    public void conflictIsResolvedByFinishedMerge() throws Exception {
        assertTrue(merge(MergeResult.RESOLVED));
        assertTrue(merge(MergeResult.LEFT));
        // The conflict is resolved with the file on disk
        verify(documentManager, times(2)).saveDocument(document);

        assertFalse(merge(MergeResult.CANCEL));
        verify(documentManager, times(2)).saveDocument(document);
    }

    /** Otherwise the changes of the server would be lost: the conflict is resolved with the local version of the file. */
    @Test
    public void conflictIsNotResolvedWithoutResult() throws Exception {
        assertFalse(merge(null));
    }

    @Test
    public void binaryFileCannotBeMerged() {
        when(documentManager.getDocument(file)).thenReturn(null);

        MergeFailedException error = assertThrows(MergeFailedException.class, () -> merge(MergeResult.RESOLVED));

        assertTrue(error.getMessage(), error.getMessage().contains("Accept Theirs or Accept Yours"));
    }

    private boolean merge(MergeResult result) throws VcsException {
        lenient().doAnswer(invocation -> {
            if (result != null) {
                callback.getValue().consume(result);
            }
            return null;
        }).when(diffManager).showMerge(project, request);

        ContentTriplet content = new ContentTriplet();
        content.baseContent = content.localContent = content.serverContent = "text";
        return new DialogContentMerger().mergeContent(content, project, file, null);
    }
}
