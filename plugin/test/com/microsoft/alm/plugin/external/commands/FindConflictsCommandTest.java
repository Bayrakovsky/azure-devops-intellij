// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.plugin.external.models.Conflict;
import com.microsoft.alm.plugin.external.models.Conflict.ConflictType;
import com.microsoft.alm.plugin.external.models.MergeConflict;
import com.microsoft.alm.plugin.external.models.MergeMapping;
import com.microsoft.alm.plugin.external.models.MergeResults;
import com.microsoft.alm.plugin.external.models.ServerStatusType;
import com.microsoft.alm.plugin.external.models.VersionSpec;
import com.microsoft.alm.plugin.external.utils.CommandUtils;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class FindConflictsCommandTest extends IdeaAbstractTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void getArgumentBuilder() {
        assertEquals("resolve -noprompt /path/project -recursive -preview",
                new FindConflictsCommand(null, "/path/project").getArgumentBuilder().toString());
    }

    @Test
    public void parseOutput_noConflicts() {
        assertEquals(Collections.emptyList(), parse(""));
    }

    @Test
    public void parseOutput_types() {
        checkConflict(ConflictType.CONTENT, "The item content has changed");
        checkConflict(ConflictType.CONTENT, "The item content and encoding have changed");
        // It was added on both sides
        checkConflict(ConflictType.CONTENT, "Another item with the same name exists on the server");
        checkConflict(ConflictType.RENAME, "The item name has changed");
        checkConflict(ConflictType.NAME_AND_CONTENT, "The item name and content have changed");
        checkConflict(ConflictType.NAME_AND_CONTENT, "The item name, content and encoding have changed");
        checkConflict(ConflictType.MERGE, "The source and target both have changes");
        checkConflict(ConflictType.MERGE, "The item content has changes");
        checkConflict(ConflictType.DELETE, "The item has already been deleted");
        checkConflict(ConflictType.DELETE, "The item has been renamed on the server");
        checkConflict(ConflictType.DELETE, "The item has changed on the server");
        checkConflict(ConflictType.DELETE, "The item has been deleted in the source branch");
        checkConflict(ConflictType.DELETE, "The item was deleted in both the source and target branches");
        checkConflict(ConflictType.DELETE_TARGET, "The item has been deleted in the target branch");
        checkConflict(ConflictType.WRITABLE, "Local file is writable");
        checkConflict(ConflictType.WRITABLE, "A writable file by the same name exists locally");
        // The server has a file with the name of a local file that is not under version control
        checkConflict(ConflictType.WRITABLE, "Local file /path/project/file.txt is writable");
        checkConflict(ConflictType.WRITABLE, "Local file C:\\project\\file.txt is writable");
    }

    @Test
    public void getConflicts_writableFile() throws Exception {
        try (FakeTf ignored = new FakeTf(temporaryFolder.getRoot(),
                "echo 'file.txt: Local file /path/file.txt is writable' >&2; exit 1")) {
            final List<Conflict> conflicts = CommandUtils.getConflicts(null, "/path", null);

            assertEquals(1, conflicts.size());
            assertEquals(ConflictType.WRITABLE, conflicts.get(0).getType());
            // The path is relative to the directory in which the tool was started
            assertEquals(temporaryFolder.getRoot().getPath() + "/file.txt", conflicts.get(0).getLocalPath());
        }
    }

    /** Without the conflict in the list the user could neither resolve it nor find out why the check-in is refused. */
    @Test
    public void getConflicts_detailsNotFound() throws Exception {
        checkDetailsNotFound("echo 'No items match /path/file.txt'");
        checkDetailsNotFound("echo 'The server does not answer' >&2; exit 100");
    }

    private void checkDetailsNotFound(final String answerToInfo) throws Exception {
        try (FakeTf ignored = new FakeTf(temporaryFolder.getRoot(), "case \"$line\" in "
                + "resolve*) echo '/path/file.txt: The source and target both have changes' >&2; exit 1;; "
                + "*) " + answerToInfo + ";; esac")) {
            final List<Conflict> conflicts = CommandUtils.getConflicts(null, temporaryFolder.getRoot().getPath(),
                    createMergeResults("$/target/file.txt", ServerStatusType.EDIT));

            assertEquals(1, conflicts.size());
            assertEquals("/path/file.txt", conflicts.get(0).getLocalPath());
            assertEquals(ConflictType.MERGE, conflicts.get(0).getType());
        }
    }

    /** The tool describes such a conflict with a path that does not exist in the workspace. */
    @Test
    public void getConflicts_renamedInSourceAndTarget() throws Exception {
        final MergeResults mergeResults = createMergeResults("$/target/c_target.txt", ServerStatusType.RENAME);
        try (FakeTf ignored = new FakeTf(temporaryFolder.getRoot(), "case \"$line\" in "
                + "resolve*) echo '/path/c_source.txt: The item name has changed' >&2; exit 1;; "
                + "*c_source.txt*) echo 'No items match /path/c_source.txt';; "
                + "*) echo 'Local information:'; echo '  Local path:  /path/c_target.txt'; "
                + "echo '  Server path: $/target/c_target.txt';; esac")) {
            final List<Conflict> conflicts =
                    CommandUtils.getConflicts(null, temporaryFolder.getRoot().getPath(), mergeResults);

            assertEquals(1, conflicts.size());
            assertEquals("/path/c_target.txt", conflicts.get(0).getLocalPath());
            assertSame(mergeResults.getMappings().get(0), ((MergeConflict) conflicts.get(0)).getMapping());
        }
    }

    /** A request for each of the conflicts would take a second or more, and the list is loaded again after each answer. */
    @Test
    public void getConflicts_itemsAreLoadedAtOnce() throws Exception {
        try (FakeTf tf = new FakeTf(temporaryFolder.getRoot(), "echo \"$line\" >> lines.txt; case \"$line\" in "
                + "resolve*) echo '/path/a.txt: The source and target both have changes' >&2; "
                + "echo '/path/file.txt: The item content has changed' >&2; "
                + "echo '/path/c.txt: The item has already been deleted' >&2; exit 1;; "
                + "*) for name in a file; do echo 'Local information:'; echo \"  Local path:  /path/$name.txt\"; "
                + "echo \"  Server path: \\$/target/$name.txt\"; echo '  Changeset:   5'; echo '  Change:      merge'; done;; esac")) {
            final List<Conflict> conflicts = CommandUtils.getConflicts(null, temporaryFolder.getRoot().getPath(),
                    createMergeResults("$/target/file.txt", ServerStatusType.EDIT));

            assertEquals(Arrays.asList(ConflictType.MERGE, ConflictType.MERGE, ConflictType.DELETE),
                    conflicts.stream().map(Conflict::getType).collect(Collectors.toList()));
            assertFalse(conflicts.get(0) instanceof MergeConflict);
            assertTrue(conflicts.get(1) instanceof MergeConflict);
            assertTrue(tf.read("lines.txt"), tf.read("lines.txt").endsWith("info -noprompt /path/a.txt /path/file.txt\n"));
        }
    }

    private static MergeResults createMergeResults(final String target, final ServerStatusType changeType) {
        return new MergeResults(
                Collections.singletonList(new MergeMapping("$/source/c_source.txt", target,
                        VersionSpec.Range.create("C5~C5"), VersionSpec.create("C4"),
                        Arrays.asList(ServerStatusType.MERGE, changeType), true)),
                Collections.emptyList(), Collections.emptyList());
    }

    @Test
    public void resolveConflicts_usualAnswers() throws Exception {
        checkAnswer("TakeTheirs", ConflictType.CONTENT, ResolveConflictsCommand.AutoResolveType.TakeTheirs);
        checkAnswer("KeepYours", ConflictType.CONTENT, ResolveConflictsCommand.AutoResolveType.KeepYours);
    }

    /** tf ignores the usual answers for a file without a pending change. */
    @Test
    public void resolveConflicts_writableFile() throws Exception {
        checkAnswer("OverwriteLocal", ConflictType.WRITABLE, ResolveConflictsCommand.AutoResolveType.TakeTheirs);
        checkAnswer("DeleteConflict", ConflictType.WRITABLE, ResolveConflictsCommand.AutoResolveType.KeepYours);
    }

    @Test
    public void resolveConflicts_differentTypes() throws Exception {
        try (FakeTf tf = new FakeTf(temporaryFolder.getRoot(),
                "echo \"$line\" >> lines.txt; echo 'Resolved /path/as is.txt as KeepYours'")) {
            final List<Conflict> resolved = CommandUtils.resolveConflictsByConflict(null, Arrays.asList(
                    new Conflict("a.txt", ConflictType.CONTENT),
                    new Conflict("b.txt", ConflictType.WRITABLE),
                    new Conflict("c.txt", ConflictType.DELETE)), ResolveConflictsCommand.AutoResolveType.KeepYours);

            assertEquals("resolve -noprompt a.txt c.txt -auto:KeepYours\nresolve -noprompt b.txt -auto:DeleteConflict\n",
                    tf.read("lines.txt"));
            assertEquals(2, resolved.size());
            assertEquals("/path/as is.txt", resolved.get(0).getLocalPath());
        }
    }

    private void checkAnswer(final String expected, final ConflictType conflict, final ResolveConflictsCommand.AutoResolveType choice)
            throws Exception {
        try (FakeTf tf = new FakeTf(temporaryFolder.getRoot(), "echo \"$line\" > line.txt")) {
            CommandUtils.resolveConflictsByConflict(null, Collections.singletonList(new Conflict("file.txt", conflict)), choice);

            assertEquals("resolve -noprompt file.txt -auto:" + expected + "\n", tf.read("line.txt"));
        }
    }

    private static void checkConflict(final ConflictType type, final String description) {
        checkConflict("/path/project/file.txt", type, "/path/project/file.txt: " + description);
        checkConflict("C:\\project\\file.txt", type, "C:\\project\\file.txt: " + description);
        // The tool prefers paths relative to its working directory. There may be no separator if this is the root.
        checkConflict("/work/project/file.txt", type, "project/file.txt: " + description);
        checkConflict("/work/file.txt", type, "file.txt: " + description);
    }

    private static void checkConflict(final String path, final ConflictType type, final String line) {
        final List<Conflict> conflicts = parse(line + "\n");
        assertEquals(line, 1, conflicts.size());
        assertEquals(line, path, conflicts.get(0).getLocalPath());
        assertEquals(line, type, conflicts.get(0).getType());
    }

    private static List<Conflict> parse(final String stderr) {
        return new FindConflictsCommand(null, "/work", "/path").parseOutput("", stderr).getConflicts();
    }
}
