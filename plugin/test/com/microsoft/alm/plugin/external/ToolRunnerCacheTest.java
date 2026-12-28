// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.util.ProgressIndicatorBase;
import com.microsoft.alm.plugin.external.commands.FakeTf;
import com.microsoft.alm.plugin.external.commands.FindConflictsCommand;
import com.microsoft.alm.plugin.external.commands.InfoCommand;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ToolRunnerCacheTest extends IdeaAbstractTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** After each command another process is started, which waits for the next one. Something may have stopped it. */
    @Test(timeout = 30_000)
    public void commandDoesNotWaitForStoppedProcess() throws Exception {
        try (FakeTf ignored = new FakeTf(folder.getRoot(), "echo 'file.txt: The item content has changed' >&2; exit 1")) {
            assertEquals(1, new FindConflictsCommand(null, "/path").runSynchronously().getConflicts().size());

            final List<ProcessHandle> waiting = getProcesses();
            assertEquals(1, waiting.size());
            waiting.get(0).destroyForcibly();
            waiting.get(0).onExit().get(10, TimeUnit.SECONDS);
            Thread.sleep(200); // the state of the Process object is updated a moment later

            assertEquals(1, new FindConflictsCommand(null, "/path").runSynchronously().getConflicts().size());
        }
    }

    @Test(timeout = 30_000)
    public void reasonOfFailedStartIsShown() throws Exception {
        try (FakeTf ignored = new FakeTf(folder.getRoot(), "exit 0")) {
            final String missing = folder.getRoot().getPath() + "/missing";
            final RuntimeException error = assertThrows(RuntimeException.class,
                    () -> new InfoCommand(null, missing, Collections.singletonList("file.txt")).runSynchronously());

            final String message = TFSVcs.convertToVcsException(error).getMessage();
            assertTrue(message, message.startsWith("The TF command could not be run: "));
            assertTrue(message, message.contains(missing));
        }
    }

    /** The server may not answer at all, and a modal progress window blocks the whole IDE. */
    @Test(timeout = 30_000)
    public void commandIsStoppedIfUserCancelsModalProgress() throws Exception {
        try (FakeTf ignored = new FakeTf(folder.getRoot(), "exec sleep 60")) {
            final ProgressIndicatorBase indicator = new ProgressIndicatorBase();
            indicator.setModalityProgress(indicator);
            assertTrue(indicator.isModal());
            final Thread user = new Thread(() -> {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ignore) {
                    // cancel at once
                }
                indicator.cancel();
            });

            user.start();
            assertThrows(ProcessCanceledException.class, () -> ProgressManager.getInstance().runProcess(
                    () -> { new InfoCommand(null, folder.getRoot().getPath(), Collections.singletonList("file.txt")).runSynchronously(); },
                    indicator));

            // One process waits for the next command
            assertEquals(1, getProcesses().stream().filter(ProcessHandle::isAlive).count());
        }
    }

    private List<ProcessHandle> getProcesses() {
        return ProcessHandle.current().children()
                .filter(process -> process.info().arguments()
                        .map(arguments -> String.join(" ", arguments).contains(folder.getRoot().getPath()))
                        .orElse(false))
                .collect(Collectors.toList());
    }
}
