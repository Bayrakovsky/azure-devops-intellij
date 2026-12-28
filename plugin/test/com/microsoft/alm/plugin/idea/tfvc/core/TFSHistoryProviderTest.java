// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.LocalFilePath;
import com.intellij.openapi.vcs.VcsConfiguration;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.history.VcsAbstractHistorySession;
import com.intellij.openapi.vcs.history.VcsAppendableHistorySessionPartner;
import com.microsoft.alm.plugin.exceptions.TeamServicesException;
import com.microsoft.alm.plugin.external.models.ChangeSet;
import com.microsoft.alm.plugin.external.utils.CommandUtils;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

@RunWith(MockitoJUnitRunner.class)
public class TFSHistoryProviderTest extends IdeaAbstractTest {
    private static final LocalFilePath PATH = new LocalFilePath("/project/file.txt", false);

    @Mock
    private Project project;
    @Mock
    private TFSVcs vcs;
    @Mock
    private VcsAppendableHistorySessionPartner partner;
    @Mock
    private MockedStatic<TFSVcs> tfsVcsStatic;
    @Mock
    private MockedStatic<CommandUtils> commandUtilsStatic;
    @Mock
    private MockedStatic<VcsConfiguration> vcsConfigurationStatic;

    private TFSHistoryProvider provider;

    @Before
    public void setUp() {
        tfsVcsStatic.when(() -> TFSVcs.getInstance(project)).thenReturn(vcs);
        tfsVcsStatic.when(() -> TFSVcs.convertToVcsException(any())).thenCallRealMethod();
        vcsConfigurationStatic.when(() -> VcsConfiguration.getInstance(project)).thenReturn(new VcsConfiguration());
        provider = new TFSHistoryProvider(project);
    }

    @Test
    public void revisionsAreReported() throws VcsException {
        mockHistory(Collections.singletonList(new ChangeSet("12", "owner", "committer",
                "2026-12-27T10:00:00.000+0300", "comment", Collections.emptyList())));

        provider.reportAppendableHistory(PATH, partner);

        VcsAbstractHistorySession session = getReportedSession();
        assertEquals(1, session.getRevisionList().size());
        assertEquals("12", session.getRevisionList().get(0).getRevisionNumber().asString());
    }

    /** The history tab can't work without a session: it would load the history of a new file forever. */
    @Test
    public void sessionOfNewFileIsEmpty() throws VcsException {
        mockHistory(Collections.emptyList());

        provider.reportAppendableHistory(PATH, partner);

        assertEquals(Collections.emptyList(), getReportedSession().getRevisionList());
    }

    @Test
    public void failureIsReadable() {
        commandUtilsStatic.when(() -> CommandUtils.getHistoryCommand(any(), eq(PATH.getPath()), any(), anyInt(), anyBoolean(), any(), anyBoolean()))
                .thenThrow(new TeamServicesException(TeamServicesException.KEY_ERROR_UNKNOWN));

        VcsException error = assertThrows(VcsException.class, () -> provider.reportAppendableHistory(PATH, partner));

        assertEquals("Unknown error occurred", error.getMessage());
        assertEquals(Collections.emptyList(), getReportedSession().getRevisionList());
    }

    private void mockHistory(List<ChangeSet> changeSets) {
        commandUtilsStatic.when(() -> CommandUtils.getHistoryCommand(any(), eq(PATH.getPath()), any(), anyInt(), anyBoolean(), any(), anyBoolean()))
                .thenReturn(changeSets);
    }

    /** @return the last session, as it replaces the other ones. */
    private VcsAbstractHistorySession getReportedSession() {
        ArgumentCaptor<VcsAbstractHistorySession> session = ArgumentCaptor.forClass(VcsAbstractHistorySession.class);
        verify(partner, atLeastOnce()).reportCreatedEmptySession(session.capture());
        return session.getValue();
    }
}
