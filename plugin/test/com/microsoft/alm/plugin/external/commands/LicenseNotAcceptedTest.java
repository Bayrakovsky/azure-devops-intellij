// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.plugin.external.models.SyncResults;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import com.microsoft.alm.plugin.idea.tfvc.ui.settings.EULADialog;
import com.microsoft.alm.plugin.idea.tfvc.ui.settings.LicenseKind;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The client refuses all commands until its license agreement is accepted.
 */
public class LicenseNotAcceptedTest extends IdeaAbstractTest {
    // Output of the client 14.135.3
    private static final String REFUSAL =
            "echo 'Error: You must accept the End User License Agreement for this product' >&2\n"
                    + "echo \"Run 'tf eula' to accept the End User License Agreement.\" >&2\n"
                    + "exit 100";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void refusalIsRecognizedByAllCommands() throws IOException {
        final String file = folder.newFile("file.txt").getPath();
        final Map<String, Command<?>> commands = new LinkedHashMap<>();
        commands.put("get", new SyncCommand(null, Collections.singletonList(file), false));
        commands.put("checkin", new CheckinCommand(null, Collections.singletonList(file), "comment", null));
        commands.put("history", new HistoryCommand(null, file, null, 1, false, "*"));
        commands.put("resolve", new FindConflictsCommand(null, file));
        commands.put("undo", new UndoCommand(null, Collections.singletonList(file)));
        commands.put("status", new StatusCommand(null, file));

        final Map<String, String> notRecognized = new LinkedHashMap<>();
        try (FakeTf ignored = new FakeTf(folder.getRoot(), REFUSAL)) {
            commands.forEach((name, command) -> {
                try {
                    notRecognized.put(name, "no error, result: " + command.runSynchronously());
                } catch (final ToolEulaNotAcceptedException e) {
                    Assert.assertEquals(LicenseKind.CommandLineClient, e.getLicenseKind());
                } catch (final RuntimeException e) {
                    notRecognized.put(name, e.toString());
                }
            });
        }

        Assert.assertEquals(Collections.emptyMap(), notRecognized);
    }

    @Test
    public void commandIsRepeatedAfterAcceptance() throws IOException {
        final String file = folder.newFile("file.txt").getPath();
        final String script = "if [ ! -f accepted ]; then\n" + REFUSAL + "\nfi\necho 'All files up to date.'";
        try (FakeTf ignored = new FakeTf(folder.getRoot(), script);
             MockedStatic<EULADialog> dialog = Mockito.mockStatic(EULADialog.class)) {
            dialog.when(() -> EULADialog.askToAccept(LicenseKind.CommandLineClient))
                    .then(invocation -> folder.newFile("accepted").exists());

            final SyncResults results = new SyncCommand(null, Collections.singletonList(file), false).runSynchronously();
            Assert.assertTrue(results.getExceptions().isEmpty());
        }
    }

    /**
     * The other threads wait for the same content, so the thread which loads it must not wait for the user.
     */
    @Test
    public void loadingOfContentDoesNotWaitForUser() throws IOException {
        final String destination = folder.getRoot().getPath() + "/content.txt";
        try (FakeTf ignored = new FakeTf(folder.getRoot(), REFUSAL);
             MockedStatic<EULADialog> dialog = Mockito.mockStatic(EULADialog.class)) {
            final Command<String> command = new DownloadCommand(null, "$/project/file.txt", 1, destination, true);
            Assert.assertThrows(ToolEulaNotAcceptedException.class, command::runSynchronously);

            dialog.verify(() -> EULADialog.requestAcceptance(LicenseKind.CommandLineClient, null));
            dialog.verifyNoMoreInteractions();
        }
    }

    @Test
    public void userSeesWhatToDo() {
        Assert.assertEquals(
                "To use TFVC, you are required to accept the license agreement.",
                TFSVcs.convertToVcsException(new ToolEulaNotAcceptedException(LicenseKind.CommandLineClient)).getMessage());
    }

    @Test
    public void errorOfConflictSearchIsShown() throws IOException {
        final String file = folder.newFile("file.txt").getPath();
        final String reason = "TF30063: You are not authorized to access https://tfs.example.com/tfs/DefaultCollection.";
        try (FakeTf ignored = new FakeTf(folder.getRoot(), "echo '" + reason + "' >&2\nexit 100")) {
            final RuntimeException error = Assert.assertThrows(
                    RuntimeException.class,
                    () -> new FindConflictsCommand(null, file).runSynchronously());
            Assert.assertEquals(reason, TFSVcs.convertToVcsException(error).getMessage().trim());
        }
    }
}
