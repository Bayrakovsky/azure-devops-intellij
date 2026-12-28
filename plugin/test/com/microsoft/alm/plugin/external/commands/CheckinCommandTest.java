// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.plugin.exceptions.TeamServicesException;
import com.microsoft.alm.plugin.external.ToolRunner;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class CheckinCommandTest extends AbstractCommandTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private List<String> files;

    @Override
    protected void doAdditionalSetup() {
        files = new ArrayList<String>();
        files.add("file1");
        files.add("file2");
        files.add("file3");
    }

    @Test
    public void testConstructor_nullContext() {
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);
    }

    @Test
    public void testConstructor_withContext() {
        final CheckinCommand cmd = new CheckinCommand(context, files, "comment", null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testConstructor_nullArgs() {
        final CheckinCommand cmd = new CheckinCommand(null, null, null, null);
    }

    @Test
    public void testGetArgumentBuilder_withContext() {
        final CheckinCommand cmd = new CheckinCommand(context, files, "comment", null);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("checkin -noprompt -collection:http://server:8080/tfs/defaultcollection ******** file1 file2 file3 -comment:comment", builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_nullContext() {
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("checkin -noprompt file1 file2 file3 -comment:comment", builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_withWorkItems() {
        final List<Integer> workItems = new ArrayList<Integer>();
        workItems.add(123);
        workItems.add(234);
        workItems.add(456);
        final CheckinCommand cmd = new CheckinCommand(context, files, "comment", workItems);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("checkin -noprompt -collection:http://server:8080/tfs/defaultcollection ******** file1 file2 file3 -comment:comment -associate:123,234,456", builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_withOneWorkItem() {
        final List<Integer> workItems = new ArrayList<Integer>();
        workItems.add(123);
        final CheckinCommand cmd = new CheckinCommand(context, files, "comment", workItems);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("checkin -noprompt -collection:http://server:8080/tfs/defaultcollection ******** file1 file2 file3 -comment:comment -associate:123", builder.toString());
    }

    @Test
    public void testParseOutput_noOutput() {
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);
        final String message = cmd.parseOutput("", "");
        Assert.assertEquals("", message);
    }

    @Test
    public void testParseOutput_noErrors() {
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);
        final String output = "/path/path:\n" +
                "Checking in edit: file1.txt\n" +
                "Checking in edit: file2.txt\n" +
                "/path2/path2:\n" +
                "Checking in add: file3.txt\n" +
                "Checking in add: file4.txt\n" +
                "\n" +
                "Changeset #20 checked in.\n";
        final String message = cmd.parseOutput(output, "");
        Assert.assertEquals("20", message);
    }

    @Test
    public void testParseOutput_errorsParsed() {
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);
        try {
            cmd.parseOutput("/Users/user/workspaceHome:\n" +
                    "Checking in edit: file1.txt\n" +
                    "Checking in edit: file2.txt\n" +
                    "Unable to perform operation on $/workspaceHome/file1.txt. The item $/workspaceHome/file1.txt is locked in workspace OtherWorkspace;User2.\n" +
                    "A newer version of $/workspaceHome/file2.txt exists on the server.",
                    "A newer version of $/workspaceHome/file2.txt exists on the server.\n");
            Assert.fail("Expected a RuntimeException with the messages");
        } catch (RuntimeException e) {
            Assert.assertEquals("Unable to perform operation on $/workspaceHome/file1.txt. The item $/workspaceHome/file1.txt is locked in workspace OtherWorkspace;User2.\n" +
                    "A newer version of $/workspaceHome/file2.txt exists on the server.", e.getMessage());
        }
    }

    @Test
    public void testParseOutput_noParsableStdoutError_surfacesStderr() {
        // stdout carries only recognized lines (a workspace path header and "Checking in" lines),
        // so the concrete failure lives only on stderr and is surfaced directly rather than as a
        // generic "unknown error".
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);
        try {
            cmd.parseOutput("/Users/user/workspaceHome:\n" +
                    "Checking in edit: file1.txt\n" +
                    "Checking in edit: file2.txt\n", "TF400324: connection error");
            Assert.fail("Expected a RuntimeException surfacing the stderr message");
        } catch (RuntimeException e) {
            Assert.assertEquals("TF400324: connection error", e.getMessage());
        }
    }

    @Test
    public void newLinesOfCommentAreKept() throws IOException {
        Assert.assertEquals("Первая строка\nSecond line\n\n\tThird line", getPassedComment("Первая строка\nSecond line\n\n\tThird line"));
    }

    @Test
    public void commentIsNotTakenForNameOfFile() throws IOException {
        Assert.assertEquals("@author fixed the build", getPassedComment("@author fixed the build"));
    }

    /** Checks in with the comment, and returns the content of the file it was passed in. */
    private String getPassedComment(final String comment) throws IOException {
        final String script = "echo \"$line\" | sed 's/.*-comment:@\\([^\" ]*\\).*/\\1/' > file\n"
                + "cp \"$(cat file)\" comment\n"
                + "echo 'Changeset #20 checked in.'";
        try (FakeTf tf = new FakeTf(temporaryFolder.getRoot(), script)) {
            Assert.assertEquals("20", new CheckinCommand(context, files, comment, null).runSynchronously());

            Assert.assertFalse("The file has to be deleted", new File(tf.read("file").trim()).exists());
            return tf.read("comment");
        }
    }

    /** The changeset is created before the work items are updated. */
    @Test
    public void checkinIsSuccessfulEvenIfWorkItemsWereNotUpdated() throws IOException {
        final String script = "echo\n"
                + "echo 'Changeset #20 checked in.'\n"
                + "echo 'TF26027: A field definition was not found.' >&2\n"
                + "exit 100";
        try (FakeTf ignored = new FakeTf(temporaryFolder.getRoot(), script)) {
            Assert.assertEquals("20", new CheckinCommand(context, files, "comment", null).runSynchronously());
        }
    }

    @Test
    public void nameOfFileIsNotTakenForNumberOfChangeset() {
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);

        Assert.assertEquals("20", cmd.parseOutput(
                "/path/path:\nChecking in edit: Issue#12.txt\n\nChangeset #20 checked in.\n", ""));
    }

    @Test
    public void reasonIsShownIfNothingWasCheckedIn() {
        assertCheckinFails(
                "No changes were matched by any arguments.",
                "No changes were matched by any arguments.\n", "");
    }

    @Test
    public void reasonIsShownIfThereIsSomethingElseInTheOutput() {
        assertCheckinFails(
                "Automatically resolved conflict: 1.txt as AcceptMerge\n"
                        + "TF14098: Access Denied: User needs Checkin permission(s) for $/project/2.txt.",
                "/path/path:\nChecking in edit: 1.txt\nAutomatically resolved conflict: 1.txt as AcceptMerge\n\nNo files checked in.\n",
                "TF14098: Access Denied: User needs Checkin permission(s) for $/project/2.txt.\n");
    }

    /** The client prints the usage of the command as well. It would hide the reason from the user. */
    @Test
    public void usageOfCommandIsNotShown() throws Exception {
        try (FakeTf tf = new FakeTf(temporaryFolder.getRoot(), "echo ' checkin command:'; echo '  Checks in pending changes'; "
                + "echo 'An argument error occurred: Work item 7 does not exist.' >&2; exit 100")) {
            final CheckinCommand cmd = new CheckinCommand(null, files, "comment", Collections.singletonList(7));

            final RuntimeException exception = Assert.assertThrows(RuntimeException.class, cmd::runSynchronously);

            Assert.assertEquals("An argument error occurred: Work item 7 does not exist.", exception.getMessage());
        }
    }

    private void assertCheckinFails(final String expectedMessage, final String stdout, final String stderr) {
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);

        final RuntimeException exception =
                Assert.assertThrows(RuntimeException.class, () -> cmd.parseOutput(stdout, stderr));

        Assert.assertEquals(expectedMessage, exception.getMessage());
    }

    @Test (expected = TeamServicesException.class)
    public void testParseOutput_errorsUnknown() {
        // Neither stdout (only recognized lines) nor stderr (blank) yields a concrete error, so the
        // generic unknown-error exception is thrown.
        final CheckinCommand cmd = new CheckinCommand(null, files, "comment", null);
        cmd.parseOutput("/Users/user/workspaceHome:\n" +
                "Checking in edit: file1.txt\n" +
                "Checking in edit: file2.txt\n", " ");
    }
}
