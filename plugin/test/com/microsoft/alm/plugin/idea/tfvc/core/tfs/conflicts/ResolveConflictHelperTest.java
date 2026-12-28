// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core.tfs.conflicts;

import com.intellij.openapi.components.ServiceManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.Pair;
import com.intellij.openapi.util.Ref;
import com.intellij.openapi.util.UserDataHolderBase;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.changes.CurrentContentRevision;
import com.intellij.openapi.vcs.update.FileGroup;
import com.intellij.openapi.vcs.update.UpdatedFiles;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.vcsUtil.VcsUtil;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.commands.ResolveConflictsCommand;
import com.microsoft.alm.plugin.external.models.ChangeSet;
import com.microsoft.alm.plugin.external.models.CheckedInChange;
import com.microsoft.alm.plugin.external.models.Conflict;
import com.microsoft.alm.plugin.external.models.MergeConflict;
import com.microsoft.alm.plugin.external.models.MergeMapping;
import com.microsoft.alm.plugin.external.models.MergeResults;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.external.models.RenameConflict;
import com.microsoft.alm.plugin.external.models.ServerStatusType;
import com.microsoft.alm.plugin.external.models.VersionSpec;
import com.microsoft.alm.plugin.external.utils.CommandUtils;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.ui.common.ModelValidationInfo;
import com.microsoft.alm.plugin.idea.tfvc.core.ClassicTfvcClient;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcClient;
import com.microsoft.alm.plugin.idea.tfvc.core.revision.TFSContentRevision;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.VersionControlPath;
import com.microsoft.alm.plugin.idea.tfvc.exceptions.MergeFailedException;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ConflictsTableModel;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ContentTriplet;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.NameMergerResolution;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ResolveConflictsModel;
import org.apache.commons.lang.StringUtils;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class ResolveConflictHelperTest extends IdeaAbstractTest {
    public final Conflict CONFLICT_RENAME = new RenameConflict("/path/to/fileRename.txt", "$/server/path", "/old/path");
    public final Conflict CONFLICT_CONTEXT = new Conflict("/path/to/fileContent.txt", Conflict.ConflictType.CONTENT);
    public final Conflict CONFLICT_BOTH = new RenameConflict("/path/to/fileBoth.txt", "$/server/path", "/old/path", Conflict.ConflictType.NAME_AND_CONTENT);

    public ResolveConflictHelper helper;
    public final List<String> updateRoots = Arrays.asList("/path");

    @Mock
    public Project mockProject;

    @Mock
    public UpdatedFiles mockUpdatedFiles;

    @Mock
    public FileGroup mockFileGroup;

    @Mock
    public ResolveConflictsModel mockResolveConflictsModel;

    @Mock
    public ProgressManager mockProgressManager;

    @Mock
    public TFSVcs mockTFSVcs;

    @Mock
    public ServerContext mockServerContext;

    @Mock
    public ConflictsTableModel mockConflictsTableModel;

    @Mock
    public FilePath mockFilePath;

    @Mock
    public ProgressIndicator mockProgressIndicator;

    @Mock
    public TFSContentRevision mockTFSContentRevision1;

    @Mock
    public TFSContentRevision mockTFSContentRevision2;

    @Mock
    public CurrentContentRevision mockCurrentContentRevision;

    @Mock
    public File mockFile;

    @Mock
    public NameMerger mockNameMerger;

    @Mock
    public ContentMerger mockContentMerger;

    @Mock
    public ContentTriplet mockContentTriplet;

    @Mock
    private MockedStatic<CommandUtils> commandUtilsStatic;

    @Mock
    private MockedStatic<ConflictsEnvironment> conflictsEnvironmentStatic;

    @Mock
    private MockedStatic<CurrentContentRevision> currentContentRevisionStatic;

    @Mock
    private MockedStatic<ProgressManager> progressManagerStatic;

    @Mock
    private MockedStatic<ServiceManager> serviceManagerStatic;

    @Mock
    private MockedStatic<TFSContentRevision> tfsContentRevisionStatic;

    @Mock
    private MockedStatic<TFSVcs> tfsVcsStatic;

    @Mock
    private MockedStatic<TfsFileUtil> tfsFileUtilStatic;

    @Mock
    private MockedStatic<TfvcClient> tfvcClientStatic;

    @Mock
    private MockedStatic<VcsUtil> vcsUtilStatic;

    @Mock
    private MockedStatic<VersionControlPath> versionControlPathStatic;


    @Before
    public void setUp() throws VcsException {
        when(mockFile.isFile()).thenReturn(true);
        when(mockFile.isDirectory()).thenReturn(false);
        when(mockUpdatedFiles.getGroupById(anyString())).thenReturn(mockFileGroup);
        when(mockTFSVcs.getServerContext(anyBoolean())).thenReturn(mockServerContext);
        when(mockResolveConflictsModel.getConflictsTableModel()).thenReturn(mockConflictsTableModel);
        when(mockProgressManager.getProgressIndicator()).thenReturn(mockProgressIndicator);

        progressManagerStatic.when(ProgressManager::getInstance).thenReturn(mockProgressManager);
        tfvcClientStatic.when(TfvcClient::getInstance).thenReturn(new ClassicTfvcClient());
        tfsVcsStatic.when(() -> TFSVcs.getInstance(mockProject)).thenReturn(mockTFSVcs);
        conflictsEnvironmentStatic.when(ConflictsEnvironment::getNameMerger).thenReturn(mockNameMerger);
        conflictsEnvironmentStatic.when(ConflictsEnvironment::getContentMerger).thenReturn(mockContentMerger);

        helper = new ResolveConflictHelper(mockProject, mockUpdatedFiles, updateRoots);
    }

    @Test
    public void testMerge_Rename_TakeTheirs() throws Exception {
        renameTest(((RenameConflict) CONFLICT_RENAME).getServerPath());
        verify(helper).resolveConflictWithProgress(eq(CONFLICT_RENAME.getLocalPath()), eq(((RenameConflict) CONFLICT_RENAME).getServerPath()), eq(ResolveConflictsCommand.AutoResolveType.TakeTheirs), eq(mockServerContext), eq(mockResolveConflictsModel), eq(true), any(NameMergerResolution.class));
    }

    @Test
    public void testMerge_Rename_KeepYours() throws Exception {
        renameTest(CONFLICT_RENAME.getLocalPath());
        verify(helper).resolveConflictWithProgress(eq(CONFLICT_RENAME.getLocalPath()), eq(ResolveConflictsCommand.AutoResolveType.KeepYours), eq(mockServerContext), eq(mockResolveConflictsModel), eq(true), any(NameMergerResolution.class));
    }

    public void renameTest(final String selectedName) throws Exception {
        helper = spy(new ResolveConflictHelper(mockProject, mockUpdatedFiles, updateRoots));
        FilePath mockRenameFilePath = mock(FilePath.class);
        when(VersionControlPath.getFilePath(CONFLICT_RENAME.getLocalPath(), false)).thenReturn(mockRenameFilePath);
        when(mockNameMerger.mergeName(anyString(), anyString(), eq(mockProject))).thenReturn(selectedName);

        helper.acceptMerge(CONFLICT_RENAME, mockResolveConflictsModel);
        verify(mockNameMerger).mergeName(anyString(), anyString(), eq(mockProject));
        verify(helper, never()).processBothConflicts(any(Conflict.class), any(ServerContext.class), any(ResolveConflictsModel.class), any(File.class), any(ContentTriplet.class), any(NameMergerResolution.class));
        verify(helper, never()).processContentConflict(any(ServerContext.class), any(ResolveConflictsModel.class), any(ContentTriplet.class), any(FilePath.class), any(NameMergerResolution.class));
    }

    @Test
    public void testMerge_Content() throws Exception {
        helper = spy(new ResolveConflictHelper(mockProject, mockUpdatedFiles, updateRoots));
        FilePath mockLocalPath = mock(FilePath.class);
        VirtualFile mockVirtualFile = mock(VirtualFile.class);
        when(mockLocalPath.getPath()).thenReturn(CONFLICT_CONTEXT.getLocalPath());
        when(VersionControlPath.getFilePath(CONFLICT_CONTEXT.getLocalPath(), false)).thenReturn(mockLocalPath);
        when(VcsUtil.getVirtualFileWithRefresh(any(File.class))).thenReturn(mockVirtualFile);
        when(mockContentMerger.mergeContent(any(ContentTriplet.class), eq(mockProject), eq(mockVirtualFile), isNull())).thenReturn(true);

        helper.acceptMerge(CONFLICT_CONTEXT, mockResolveConflictsModel);
        verify(helper).populateThreeWayDiffWithProgress(CONFLICT_CONTEXT, new File(CONFLICT_CONTEXT.getLocalPath()), mockLocalPath, mockServerContext);
        verify(mockContentMerger).mergeContent(any(ContentTriplet.class), eq(mockProject), eq(mockVirtualFile), isNull());
        verify(helper).resolveConflictWithProgress(eq(CONFLICT_CONTEXT.getLocalPath()), eq(ResolveConflictsCommand.AutoResolveType.KeepYours), eq(mockServerContext), eq(mockResolveConflictsModel), eq(true), any());
        verify(helper, never()).processBothConflicts(any(Conflict.class), any(ServerContext.class), any(ResolveConflictsModel.class), any(File.class), any(ContentTriplet.class), any(NameMergerResolution.class));
        verify(helper, never()).processRenameConflict(any(Conflict.class), any(ServerContext.class), any(ResolveConflictsModel.class), any(NameMergerResolution.class));
    }

    @Test
    public void testMerge_NotPossible() throws Exception {
        checkMergeNotPossible(Conflict.ConflictType.WRITABLE, TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_WRITABLE);
        // The details of these conflicts were not found
        checkMergeNotPossible(Conflict.ConflictType.RENAME, TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_UNKNOWN);
        checkMergeNotPossible(Conflict.ConflictType.NAME_AND_CONTENT, TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_UNKNOWN);
        checkMergeNotPossible(Conflict.ConflictType.MERGE, TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_UNKNOWN);
    }

    private void checkMergeNotPossible(final Conflict.ConflictType type, final String messageKey) throws Exception {
        try {
            helper.acceptMerge(new Conflict("/path/file.txt", type), mockResolveConflictsModel);
            fail("The conflict cannot be merged: " + type);
        } catch (MergeFailedException e) {
            assertEquals(TfPluginBundle.message(messageKey), e.getMessage());
        }
    }

    @Test(expected = VcsException.class)
    public void testMerge_Content_VirtualFileException() throws Exception {
        FilePath mockLocalPath = mock(FilePath.class);
        when(mockLocalPath.getPath()).thenReturn(CONFLICT_CONTEXT.getLocalPath());
        when(VersionControlPath.getFilePath(CONFLICT_CONTEXT.getLocalPath(), false)).thenReturn(mockLocalPath);
        when(VcsUtil.getVirtualFileWithRefresh(any(File.class))).thenReturn(null);

        helper.acceptMerge(CONFLICT_CONTEXT, mockResolveConflictsModel);
    }

    @Test
    public void testMerge_Both_TakeTheirs() throws Exception {
        bothTest(((RenameConflict) CONFLICT_BOTH).getServerPath());
        verify(helper).resolveConflictWithProgress(eq(CONFLICT_BOTH.getLocalPath()), eq(ResolveConflictsCommand.AutoResolveType.TakeTheirs), eq(mockServerContext), eq(mockResolveConflictsModel), eq(false), any(NameMergerResolution.class));
    }

    @Test
    public void testMerge_Both_KeepYours() throws Exception {
        bothTest(CONFLICT_BOTH.getLocalPath());
    }

    public void bothTest(final String selectedName) throws Exception {
        helper = spy(new ResolveConflictHelper(mockProject, mockUpdatedFiles, updateRoots));

        FilePath mockLocalPath = mock(FilePath.class);
        when(mockLocalPath.getPath()).thenReturn(CONFLICT_BOTH.getLocalPath());

        FilePath mockServerPath = mock(FilePath.class);
        when(mockServerPath.getPath()).thenReturn(((RenameConflict) CONFLICT_BOTH).getServerPath());

        VirtualFile mockVirtualFile = mock(VirtualFile.class);
        when(VcsUtil.getVirtualFileWithRefresh(any(File.class))).thenReturn(mockVirtualFile);

        when(mockNameMerger.mergeName(anyString(), anyString(), eq(mockProject))).thenReturn(selectedName);

        when(VersionControlPath.getFilePath(eq(((RenameConflict) CONFLICT_BOTH).getServerPath()), anyBoolean())).thenReturn(mockServerPath);

        when(VersionControlPath.getFilePath(CONFLICT_BOTH.getLocalPath(), false)).thenReturn(mockLocalPath);
        when(mockContentMerger.mergeContent(any(ContentTriplet.class), eq(mockProject), eq(mockVirtualFile), isNull())).thenReturn(true);

        helper.acceptMerge(CONFLICT_BOTH, mockResolveConflictsModel);
        verify(helper).populateThreeWayDiffWithProgress(CONFLICT_BOTH, new File(CONFLICT_BOTH.getLocalPath()), mockLocalPath, mockServerContext);
        verify(mockNameMerger).mergeName(anyString(), anyString(), eq(mockProject));
        verify(mockContentMerger).mergeContent(any(ContentTriplet.class), eq(mockProject), eq(mockVirtualFile), isNull());
        verify(helper).resolveConflictWithProgress(eq(selectedName), eq(ResolveConflictsCommand.AutoResolveType.KeepYours), eq(mockServerContext), eq(mockResolveConflictsModel), eq(true), any(NameMergerResolution.class));
    }

    @Test
    public void testResolveConflict_Happy() throws Exception {
        when(CommandUtils.resolveConflictsByPath(mockServerContext, Arrays.asList(CONFLICT_BOTH.getLocalPath()), ResolveConflictsCommand.AutoResolveType.KeepYours)).thenReturn(Arrays.asList(CONFLICT_BOTH));
        helper.resolveConflict(CONFLICT_BOTH.getLocalPath(), ((RenameConflict) CONFLICT_BOTH).getServerPath(), ResolveConflictsCommand.AutoResolveType.KeepYours, mockServerContext, mockResolveConflictsModel, true, null);

        verify(mockUpdatedFiles).getGroupById(FileGroup.MERGED_ID);
        verify(mockFileGroup).add(((RenameConflict) CONFLICT_BOTH).getServerPath(), TFSVcs.getKey(), null);
    }

    @Test(expected = VcsException.class)
    public void testResolveConflict_Exception() throws Exception {
        when(CommandUtils.resolveConflictsByPath(mockServerContext, Arrays.asList(CONFLICT_BOTH.getLocalPath()), ResolveConflictsCommand.AutoResolveType.KeepYours)).thenThrow(new RuntimeException("Test Error"));
        helper.resolveConflict(CONFLICT_BOTH.getLocalPath(), CONFLICT_BOTH.getLocalPath(), ResolveConflictsCommand.AutoResolveType.KeepYours, mockServerContext, mockResolveConflictsModel, true, null);
    }

    private void mockGetStatusForFiles(PendingChange pendingChangeOriginal, Conflict conflict) {
        when(
                CommandUtils.getStatusForFiles(
                        eq(mockProject),
                        eq(mockServerContext),
                        eq(Collections.singletonList(conflict.getLocalPath()))))
                .thenReturn(Collections.singletonList(pendingChangeOriginal));
    }

    @Test
    public void testPopulateThreeWayDiff_ContentsChangeOnly() throws Exception {
        PendingChange pendingChangeOriginal = new PendingChange("$/server/path/file.txt", "/path/to/file.txt", "10", "domain/user", "2016-09-14T16:10:08.487-0400", "none", "edit", "workspace1", "computer1", false, StringUtils.EMPTY);
        CheckedInChange checkedInChange = new CheckedInChange("$/server/path/file.txt", "edit", "9", "2016-09-10T16:10:08.487-0400");
        ChangeSet changeSet = new ChangeSet("9", "domain/user", "domain/user", "2016-09-14T16:10:08.487-0400", "comment", Arrays.asList(checkedInChange));

        mockGetStatusForFiles(pendingChangeOriginal, CONFLICT_CONTEXT);
        when(CommandUtils.getLastHistoryEntryForAnyUser(mockServerContext, CONFLICT_CONTEXT.getLocalPath())).thenReturn(changeSet);
        when(TFSContentRevision.create(mockProject, mockFilePath, Integer.parseInt(pendingChangeOriginal.getVersion()), pendingChangeOriginal.getDate())).thenReturn(mockTFSContentRevision1);
        when(TFSContentRevision.create(mockProject, mockFilePath, changeSet.getIdAsInt(), changeSet.getDate())).thenReturn(mockTFSContentRevision2);
        when(CurrentContentRevision.create(mockFilePath)).thenReturn(mockCurrentContentRevision);
        when(mockTFSContentRevision1.getContent()).thenReturn("Content of the original file");
        when(mockTFSContentRevision2.getContent()).thenReturn("Content of the server file");
        when(mockCurrentContentRevision.getContent()).thenReturn("Content of the local file");
        ContentTriplet contentTriplet = new ContentTriplet();

        helper.populateThreeWayDiff(CONFLICT_CONTEXT, mockFile, mockFilePath, mockServerContext, contentTriplet);
        assertEquals("Content of the original file", contentTriplet.baseContent);
        assertEquals("Content of the local file", contentTriplet.localContent);
        assertEquals("Content of the server file", contentTriplet.serverContent);
    }

    @Test
    public void testPopulateThreeWayDiff_ContentBothChange() throws Exception {
        FilePath mockRenameFilePath = mock(FilePath.class);
        PendingChange pendingChangeOriginal = new PendingChange("$/server/path/file.txt", "/path/to/file.txt", "10", "domain/user", "2016-09-14T16:10:08.487-0400", "none", "edit", "workspace1", "computer1", false, StringUtils.EMPTY);
        CheckedInChange checkedInChange = new CheckedInChange("$/server/path/file.txt", "edit", "9", "2016-09-10T16:10:08.487-0400");
        ChangeSet changeSet = new ChangeSet("9", "domain/user", "domain/user", "2016-09-14T16:10:08.487-0400", "comment", Arrays.asList(checkedInChange));

        when(VersionControlPath.getFilePath(CONFLICT_BOTH.getLocalPath(), false)).thenReturn(mockRenameFilePath);
        when(CommandUtils.getLastHistoryEntryForAnyUser(mockServerContext, ((RenameConflict) CONFLICT_BOTH).getServerPath())).thenReturn(changeSet);
        mockGetStatusForFiles(pendingChangeOriginal, CONFLICT_BOTH);
        when(TFSContentRevision.createRenameRevision(mockProject, mockRenameFilePath, Integer.parseInt(pendingChangeOriginal.getVersion()), pendingChangeOriginal.getDate(), ((RenameConflict) CONFLICT_BOTH).getOldPath())).thenReturn(mockTFSContentRevision1);
        when(TFSContentRevision.createRenameRevision(mockProject, mockRenameFilePath, Integer.parseInt(changeSet.getId()), changeSet.getDate(), ((RenameConflict) CONFLICT_BOTH).getServerPath())).thenReturn(mockTFSContentRevision2);
        when(CurrentContentRevision.create(mockFilePath)).thenReturn(mockCurrentContentRevision);
        when(mockTFSContentRevision1.getContent()).thenReturn("Content of the original file");
        when(mockTFSContentRevision2.getContent()).thenReturn("Content of the server file");
        when(mockCurrentContentRevision.getContent()).thenReturn("Content of the local file");
        ContentTriplet contentTriplet = new ContentTriplet();

        helper.populateThreeWayDiff(CONFLICT_BOTH, mockFile, mockFilePath, mockServerContext, contentTriplet);
        assertEquals("Content of the original file", contentTriplet.baseContent);
        assertEquals("Content of the local file", contentTriplet.localContent);
        assertEquals("Content of the server file", contentTriplet.serverContent);
    }

    /** A merge with a conflict isn't a pending change until the conflict is resolved. */
    @Test
    public void testPopulateThreeWayDiff_MergeWithoutPendingChange() throws Exception {
        when(CommandUtils.getMergeBase(mockServerContext, "/path/to", "$/project/main/file.txt", "$/project/dev/file.txt"))
                .thenReturn(Pair.create("$/project/dev/file.txt", 120));
        when(TFSContentRevision.createRenameRevision(mockProject, mockFilePath, 120, StringUtils.EMPTY, "$/project/dev/file.txt"))
                .thenReturn(mockTFSContentRevision1);
        when(mockTFSContentRevision1.getContent()).thenReturn("Content of the base file");

        ContentTriplet contentTriplet = populateMergeConflict();

        assertEquals("Content of the base file", contentTriplet.baseContent);
        assertEquals("Content of the local file", contentTriplet.localContent);
        assertEquals("Content of the server file", contentTriplet.serverContent);
    }

    @Test
    public void testPopulateThreeWayDiff_MergeWithoutBase() throws Exception {
        ContentTriplet contentTriplet = populateMergeConflict();

        assertEquals(StringUtils.EMPTY, contentTriplet.baseContent);
        assertEquals("Content of the local file", contentTriplet.localContent);
        assertEquals("Content of the server file", contentTriplet.serverContent);
    }

    private ContentTriplet populateMergeConflict() throws VcsException {
        FilePath mockParentPath = mock(FilePath.class);
        when(mockParentPath.getPath()).thenReturn("/path/to");
        when(mockFilePath.getParentPath()).thenReturn(mockParentPath);
        when(TFSContentRevision.createRenameRevision(mockProject, mockFilePath, 150, StringUtils.EMPTY, "$/project/main/file.txt"))
                .thenReturn(mockTFSContentRevision2);
        when(CurrentContentRevision.create(mockFilePath)).thenReturn(mockCurrentContentRevision);
        when(mockTFSContentRevision2.getContent()).thenReturn("Content of the server file");
        when(mockCurrentContentRevision.getContent()).thenReturn("Content of the local file");
        MergeConflict conflict = new MergeConflict("/path/to/file.txt", new MergeMapping(
                "$/project/main/file.txt", "$/project/dev/file.txt",
                VersionSpec.Range.create("C140~C150"), VersionSpec.create(130),
                Arrays.asList(ServerStatusType.MERGE, ServerStatusType.EDIT), true));

        ContentTriplet contentTriplet = new ContentTriplet();
        helper.populateThreeWayDiff(conflict, mockFile, mockFilePath, mockServerContext, contentTriplet);
        return contentTriplet;
    }

    /** The other side of this conflict is the source of a merge, and only "tf merge" tells its name. */
    @Test
    public void testPopulateThreeWayDiff_UnknownSourceOfMerge() throws Exception {
        assertFalse(isMergePossible("merge", "10", "10"));
        assertFalse(isMergePossible("merge", "10", "12"));
        assertFalse(isMergePossible("merge, edit", "10", "10"));
        // The merge is finished, and there is a new version of the file itself
        assertTrue(isMergePossible("merge, edit", "10", "12"));
        assertTrue(isMergePossible("edit", "10", "12"));
    }

    private boolean isMergePossible(final String change, final String localVersion, final String serverVersion) throws VcsException {
        mockGetStatusForFiles(new PendingChange("$/server/file.txt", CONFLICT_CONTEXT.getLocalPath(), localVersion, "user",
                "2016-09-14T16:10:08.487-0400", "none", change, "workspace1", "computer1", false, StringUtils.EMPTY), CONFLICT_CONTEXT);
        when(CommandUtils.getLastHistoryEntryForAnyUser(mockServerContext, CONFLICT_CONTEXT.getLocalPath()))
                .thenReturn(new ChangeSet(serverVersion, "user", "user", "2016-09-14T16:10:08.487-0400", "comment", Collections.emptyList()));
        commandUtilsStatic.when(() -> CommandUtils.isMergeUnresolved(anyList(), anyInt(), anyInt())).thenCallRealMethod();
        when(TFSContentRevision.create(eq(mockProject), eq(mockFilePath), anyInt(), anyString())).thenReturn(mockTFSContentRevision1);
        when(CurrentContentRevision.create(mockFilePath)).thenReturn(mockCurrentContentRevision);
        try {
            helper.populateThreeWayDiff(CONFLICT_CONTEXT, mockFile, mockFilePath, mockServerContext, new ContentTriplet());
            return true;
        } catch (MergeFailedException e) {
            assertEquals(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR_CANNOT_MERGE_UNKNOWN), e.getMessage());
            return false;
        }
    }

    /** The user may resolve the conflicts of a merge later. By then nothing else tells its source. */
    @Test
    public void testFindConflicts_SourcesOfMergesAreKept() throws Exception {
        final UserDataHolderBase userData = new UserDataHolderBase();
        doAnswer(invocation -> {
            userData.putUserData(invocation.<Key<Object>>getArgument(0), invocation.getArgument(1));
            return null;
        }).when(mockProject).putUserData(any(), any());
        when(mockProject.getUserData(any())).thenAnswer(invocation -> userData.getUserData(invocation.<Key<Object>>getArgument(0)));
        final MergeMapping first = createMapping("$/target/first.txt");
        final MergeMapping second = createMapping("$/target/second.txt");
        final MergeMapping withoutConflict = createMapping("$/target/third.txt");
        final MergeResults mergeResults = new MergeResults(Arrays.asList(first, second, withoutConflict),
                Collections.emptyList(), Collections.emptyList());

        assertEquals(mergeResults.getMappings(), findConflicts(
                new ResolveConflictHelper(mockProject, null, updateRoots, mergeResults), first, second));

        // An update shows the same conflicts again, and the user resolves one of them
        final ResolveConflictHelper update = new ResolveConflictHelper(mockProject, mockUpdatedFiles, updateRoots);
        assertEquals(Arrays.asList(first, second), findConflicts(update, first, second));
        assertEquals(Arrays.asList(first, second), findConflicts(update, second));

        // The next merge does not show the conflicts of the other folder
        final MergeMapping other = createMapping("$/target/other.txt");
        final ResolveConflictHelper nextMerge = new ResolveConflictHelper(mockProject, null, updateRoots,
                new MergeResults(Collections.singletonList(other), Collections.emptyList(), Collections.emptyList()));
        assertEquals(Arrays.asList(other, second), findConflicts(nextMerge, other));
        assertEquals(Arrays.asList(other, second), findConflicts(nextMerge));

        assertEquals(Collections.singletonList(second), findConflicts(update));
        assertEquals(Collections.emptyList(), findConflicts(update));
    }

    private static MergeMapping createMapping(final String target) {
        return new MergeMapping("$/source/file.txt", target, VersionSpec.Range.create("C140~C150"), VersionSpec.create(130),
                Arrays.asList(ServerStatusType.MERGE, ServerStatusType.EDIT), true);
    }

    /** @return the merges the helper has used to look for the details of the conflicts */
    private List<MergeMapping> findConflicts(final ResolveConflictHelper helper, final MergeMapping... found) throws VcsException {
        final Ref<MergeResults> usedResults = Ref.create();
        commandUtilsStatic.when(() -> CommandUtils.getConflicts(any(), anyString(), any())).thenAnswer(invocation -> {
            usedResults.set(invocation.getArgument(2));
            return Arrays.stream(found).map(mapping -> new MergeConflict("/path/file.txt", mapping)).collect(Collectors.toList());
        });
        helper.findConflicts(mockResolveConflictsModel);
        return usedResults.isNull() ? Collections.emptyList() : usedResults.get().getMappings();
    }

    @Test(expected = VcsException.class)
    public void testPopulateThreeWayDiff_Exception() throws Exception {
        when(CommandUtils.getStatusForFiles(eq(mockProject), eq(mockServerContext), anyList()))
                .thenThrow(new RuntimeException("Test Error"));
        helper.populateThreeWayDiff(CONFLICT_BOTH, mockFile, mockFilePath, mockServerContext, mockContentTriplet);
    }

    @Test
    public void testAcceptTheirs() {
        helper.acceptChanges("/path/to/file_with_conflict", ResolveConflictsCommand.AutoResolveType.TakeTheirs);

        verify(mockUpdatedFiles).getGroupById(FileGroup.UPDATED_ID);
        verify(mockFileGroup).add("/path/to/file_with_conflict", TFSVcs.getKey(), null);
    }

    @Test
    public void testAcceptYours() {
        helper.acceptChanges("/path/to/file_with_conflict", ResolveConflictsCommand.AutoResolveType.KeepYours);

        verify(mockUpdatedFiles).getGroupById(FileGroup.SKIPPED_ID);
        verify(mockFileGroup).add("/path/to/file_with_conflict", TFSVcs.getKey(), null);
    }

    @Test
    public void testSkip() {
        helper.skip(Arrays.asList(new Conflict("/path/to/file1", Conflict.ConflictType.CONTENT), new Conflict("/path/to/file2", Conflict.ConflictType.RENAME)));

        verify(mockUpdatedFiles, times(2)).getGroupById(FileGroup.SKIPPED_ID);
        verify(mockFileGroup).add("/path/to/file1", TFSVcs.getKey(), null);
        verify(mockFileGroup).add("/path/to/file2", TFSVcs.getKey(), null);
        verifyNoMoreInteractions(mockFileGroup, mockUpdatedFiles);
    }

    @Test
    public void testIsNameConflict_TrueRename() {
        assertTrue(helper.isNameConflict(new Conflict("/path/to/file1", Conflict.ConflictType.RENAME)));
    }

    @Test
    public void testIsNameConflict_TrueBoth() {
        assertTrue(helper.isNameConflict(new Conflict("/path/to/file1", Conflict.ConflictType.NAME_AND_CONTENT)));
    }

    @Test
    public void testIsNameConflict_FalseContent() {
        assertFalse(helper.isNameConflict(new Conflict("/path/to/file1", Conflict.ConflictType.CONTENT)));
    }

    @Test
    public void testIsContentConflict_TrueContent() {
        assertTrue(helper.isContentConflict(new Conflict("/path/to/file1", Conflict.ConflictType.CONTENT)));
    }

    @Test
    public void testIsContentConflict_TrueBoth() {
        assertTrue(helper.isContentConflict(new Conflict("/path/to/file1", Conflict.ConflictType.NAME_AND_CONTENT)));
    }

    @Test
    public void testIsContentConflict_FalseRename() {
        assertFalse(helper.isContentConflict(new Conflict("/path/to/file1", Conflict.ConflictType.RENAME)));
    }

    @Test
    public void testAcceptChange_GetConflictsException() {
        when(CommandUtils.getConflicts(any(), anyString(), any())).thenThrow(new RuntimeException("Test Error"));
        when(CommandUtils.resolveConflictsByConflict(any(), eq(Arrays.asList(CONFLICT_RENAME)), eq(ResolveConflictsCommand.AutoResolveType.TakeTheirs))).thenReturn(Arrays.asList(CONFLICT_RENAME));
        helper.acceptChange(Arrays.asList(CONFLICT_RENAME), mock(ProgressIndicator.class), mockProject, ResolveConflictsCommand.AutoResolveType.TakeTheirs, mockResolveConflictsModel);

        ArgumentCaptor<ModelValidationInfo> args = ArgumentCaptor.forClass(ModelValidationInfo.class);
        verify(mockResolveConflictsModel).addError(args.capture());
        assertEquals(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_LOAD_ERROR), args.getValue().getValidationMessage());
    }

    @Test
    public void testAcceptChange_ResolveConflictException() {
        when(CommandUtils.getConflicts(any(ServerContext.class), anyString(), any(MergeResults.class))).thenReturn(Arrays.asList(CONFLICT_RENAME));
        when(CommandUtils.resolveConflictsByConflict(any(ServerContext.class), eq(Arrays.asList(CONFLICT_RENAME)), eq(ResolveConflictsCommand.AutoResolveType.TakeTheirs))).thenThrow(new RuntimeException("Test Error"));
        helper.acceptChange(Arrays.asList(CONFLICT_RENAME), mock(ProgressIndicator.class), mockProject, ResolveConflictsCommand.AutoResolveType.TakeTheirs, mockResolveConflictsModel);

        ArgumentCaptor<ModelValidationInfo> args = ArgumentCaptor.forClass(ModelValidationInfo.class);
        verify(mockResolveConflictsModel).addError(args.capture());
        assertEquals(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_CONFLICT_MERGE_ERROR, CONFLICT_RENAME.getLocalPath(), "Test Error"), args.getValue().getValidationMessage());
    }

    @Test
    public void testAcceptChange_Happy() {
        when(CommandUtils.getConflicts(any(ServerContext.class), anyString(), any(MergeResults.class))).thenReturn(Arrays.asList(CONFLICT_RENAME, CONFLICT_CONTEXT));
        when(CommandUtils.resolveConflictsByConflict(any(ServerContext.class), eq(Arrays.asList(CONFLICT_CONTEXT)), eq(ResolveConflictsCommand.AutoResolveType.TakeTheirs))).thenReturn(Arrays.asList(CONFLICT_CONTEXT));
        when(CommandUtils.resolveConflictsByConflict(any(ServerContext.class), eq(Arrays.asList(CONFLICT_RENAME)), eq(ResolveConflictsCommand.AutoResolveType.TakeTheirs))).thenReturn(Arrays.asList(CONFLICT_RENAME));
        helper.acceptChange(Arrays.asList(CONFLICT_RENAME, CONFLICT_CONTEXT), mock(ProgressIndicator.class), mockProject, ResolveConflictsCommand.AutoResolveType.TakeTheirs, mockResolveConflictsModel);

        verify(mockResolveConflictsModel, never()).addError(any(ModelValidationInfo.class));
        verify(mockUpdatedFiles, times(2)).getGroupById(FileGroup.UPDATED_ID);
        verify(mockFileGroup).add(((RenameConflict) CONFLICT_RENAME).getServerPath(), TFSVcs.getKey(), null);
        verify(mockFileGroup).add(CONFLICT_CONTEXT.getLocalPath(), TFSVcs.getKey(), null);
    }

    @Test
    public void testAcceptChange_Skipped() {
        when(CommandUtils.getConflicts(any(ServerContext.class), anyString(), any(MergeResults.class))).thenReturn(Arrays.asList(CONFLICT_RENAME));
        // return empty lit since nothing was resolved and instead skipped
        when(CommandUtils.resolveConflictsByConflict(any(ServerContext.class), eq(Arrays.asList(CONFLICT_RENAME)), eq(ResolveConflictsCommand.AutoResolveType.TakeTheirs))).thenReturn(Collections.EMPTY_LIST);
        helper.acceptChange(Arrays.asList(CONFLICT_RENAME), mock(ProgressIndicator.class), mockProject, ResolveConflictsCommand.AutoResolveType.TakeTheirs, mockResolveConflictsModel);

        verify(mockResolveConflictsModel, never()).addError(any(ModelValidationInfo.class));
        verify(mockUpdatedFiles).getGroupById(FileGroup.SKIPPED_ID);
        verify(mockFileGroup).add(CONFLICT_RENAME.getLocalPath(), TFSVcs.getKey(), null);
    }
}