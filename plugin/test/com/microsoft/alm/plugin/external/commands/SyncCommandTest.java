// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.plugin.external.ToolRunner;
import com.microsoft.alm.plugin.external.exceptions.DollarInPathException;
import com.microsoft.alm.plugin.external.models.SyncResults;
import org.junit.Assert;
import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SyncCommandTest extends AbstractCommandTest {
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
        final SyncCommand cmd = new SyncCommand(null, files, true);
        Assert.assertFalse(cmd.shouldThrowBadExitCode());
    }

    @Test
    public void testConstructor_withContext() {
        final SyncCommand cmd = new SyncCommand(context, files, true);
        Assert.assertFalse(cmd.shouldThrowBadExitCode());
    }

    @Test(expected = IllegalArgumentException.class)
    public void testConstructor_nullArgs() {
        final SyncCommand cmd = new SyncCommand(null, null, false);
        Assert.assertFalse(cmd.shouldThrowBadExitCode());
    }

    @Test
    public void testConstructor_shouldThrowBadExitCode() {
        final SyncCommand cmd = new SyncCommand(null, files, false, true);
        Assert.assertTrue(cmd.shouldThrowBadExitCode());
    }

    @Test
    public void testConstructor_force() {
        final SyncCommand cmd = new SyncCommand(null, files, false, false, true);
        Assert.assertFalse(cmd.shouldThrowBadExitCode());
    }

    @Test
    public void testGetArgumentBuilder_withContext() {
        final SyncCommand cmd = new SyncCommand(context, files, true);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("get -noprompt -collection:http://server:8080/tfs/defaultcollection ******** file1 file2 file3 -recursive", builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_nullContext() {
        final SyncCommand cmd = new SyncCommand(null, files, true);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("get -noprompt file1 file2 file3 -recursive", builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_withForce() {
        final SyncCommand cmd = new SyncCommand(context, files, true, false, true);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("get -noprompt -collection:http://server:8080/tfs/defaultcollection ******** file1 file2 file3 -recursive -force", builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_withNoForce() {
        final SyncCommand cmd = new SyncCommand(context, files, true, false, false);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("get -noprompt -collection:http://server:8080/tfs/defaultcollection ******** file1 file2 file3 -recursive", builder.toString());
    }

    @Test
    public void testParseOutput_noOutput() {
        final SyncCommand cmd = new SyncCommand(null, files, true);
        final SyncResults results = cmd.parseOutput("", "");
        Assert.assertEquals(false, results.doConflictsExists());
        Assert.assertEquals(0, results.getDeletedFiles().size());
        Assert.assertEquals(0, results.getExceptions().size());
        Assert.assertEquals(0, results.getNewFiles().size());
        Assert.assertEquals(0, results.getUpdatedFiles().size());
    }

    @Test
    public void testParseOutput_updateToDate() {
        final SyncCommand cmd = new SyncCommand(null, files, true);
        final SyncResults results = cmd.parseOutput("All files up to date.", "");
        Assert.assertEquals(false, results.doConflictsExists());
        Assert.assertEquals(0, results.getDeletedFiles().size());
        Assert.assertEquals(0, results.getExceptions().size());
        Assert.assertEquals(0, results.getNewFiles().size());
        Assert.assertEquals(0, results.getUpdatedFiles().size());
    }

    @Test
    public void testParseOutput_noErrors() {
        final SyncCommand cmd = new SyncCommand(null, files, true);
        final String output = "D:\\tmp\\test:\n" +
                "Getting addFold\n" +
                "Getting addFold-branch\n" +
                "\n" +
                "D:\\tmp\\test\\addFold-branch:\n" +
                "Getting testHereRename.txt\n" +
                "\n" +
                "D:\\tmp\\test\\addFold:\n" +
                "Getting testHere3\n" +
                "Getting testHereRename7.txt\n" +
                "\n" +
                "D:\\tmp\\test:\n" +
                "Getting Rename2.txt\n" +
                "Replacing test3.txt\n" +
                "Getting TestAdd.txt\n" +
                "Deleting TestDelete.txt\n" +
                "Deleting TestDelete2.txt\n" +
                "\n" +
                "---- Summary: 1 conflicts, 0 warnings, 0 errors ----\n" +
                "Conflict D:\\tmp\\test\\test_renamed.txt - Unable to perform the get operation because you have a conflicting rename, edit";
        final String stderr = "Conflict test_renamed.txt - Unable to perform the get operation because you have a conflicting rename, edit\n";
        final SyncResults results = cmd.parseOutput(output, stderr);
        Assert.assertEquals(true, results.doConflictsExists());
        Assert.assertEquals(2, results.getDeletedFiles().size());
        Assert.assertEquals(0, results.getExceptions().size());
        Assert.assertEquals(7, results.getNewFiles().size());
        Assert.assertEquals(1, results.getUpdatedFiles().size());
    }

    /** The user has nothing to do, but the file has changed and has to be listed in the results of the update. */
    @Test
    public void testParseOutput_automaticMerge() {
        final SyncCommand cmd = new SyncCommand(null, files, true);
        final SyncResults results = cmd.parseOutput(
                "/path/my project:\n" +
                        "Automatically resolved conflict: edit: /path/my project/as is.txt as Auto Merge\n" +
                        "Automatically resolved conflict: rename, edit: C:\\tmp\\test.txt as Take Theirs\n" +
                        "Replacing other.txt\n",
                "Conflict as is.txt - Unable to perform the get operation because you have a conflicting edit\n" +
                        "Conflict test.txt - Unable to perform the get operation because you have a conflicting rename, edit\n");

        Assert.assertEquals(Arrays.asList("/path/my project/as is.txt", "C:\\tmp\\test.txt"), results.getMergedFiles());
        Assert.assertEquals(Collections.singletonList(new File("/path/my project", "other.txt").getPath()), results.getUpdatedFiles());
        Assert.assertEquals(Collections.emptyList(), results.getExceptions());
        Assert.assertTrue("Other conflicts may be left", results.doConflictsExists());
    }

    /** The local file is not under version control, the user has to choose one of the two files. */
    @Test
    public void testParseOutput_writableFile() {
        final SyncCommand cmd = new SyncCommand(null, files, true);
        final SyncResults results = cmd.parseOutput("/path/project:\n",
                "Warning file.txt - Unable to perform the get operation because it is writable\n");

        Assert.assertTrue(results.doConflictsExists());
        Assert.assertEquals(Collections.emptyList(), results.getExceptions());
    }

    @Test
    public void testParseOutput_errors() {
        final SyncCommand cmd = new SyncCommand(null, files, true);
        final String output = "D:\\tmp\\test:\n" +
                "Getting addFold\n" +
                "Deleting TestDelete2.txt\n" +
                "\n" +
                "---- Summary: 0 conflicts, 0 warnings, 1 errors ----\n" +
                "Unable to get test4.txt because it is locked by another user.\n";
        final String stderr = "Unable to get test4.txt because it is locked by another user.";
        final SyncResults results = cmd.parseOutput(output, stderr);
        Assert.assertEquals(false, results.doConflictsExists());
        Assert.assertEquals(1, results.getDeletedFiles().size());
        Assert.assertEquals(1, results.getExceptions().size());
        Assert.assertEquals(1, results.getNewFiles().size());
        Assert.assertEquals(0, results.getUpdatedFiles().size());
        Assert.assertEquals(stderr, results.getExceptions().get(0).getMessage());
    }

    /** tf repeats all the messages in its summary, but there is a summary only after 10 operations or more. */
    @Test
    public void allProblemsAreReportedIfThereIsNoSummary() {
        final SyncCommand cmd = new SyncCommand(null, files, true);
        final String warning1 = "Warning - Unable to refresh 1.txt because you have a pending edit.";
        final String warning2 = "Warning - Unable to refresh 2.txt because you have a pending edit.";
        final String error = "TF10141: No files checked in: resolve the conflicts and try again.";

        final SyncResults results = cmd.parseOutput(
                "/path/project:\nGetting 3.txt\n",
                warning1 + "\n" + warning2 + "\n" + error + "\n");

        Assert.assertEquals(3, results.getExceptions().size());
        Assert.assertEquals(warning1, results.getExceptions().get(0).getMessage());
        Assert.assertTrue(results.getExceptions().get(0).isWarning());
        Assert.assertEquals(warning2, results.getExceptions().get(1).getMessage());
        Assert.assertEquals(error, results.getExceptions().get(2).getMessage());
        Assert.assertFalse(results.getExceptions().get(2).isWarning());
    }

    @Test
    public void problemsRepeatedInTheSummaryAreReportedOnce() {
        final SyncCommand cmd = new SyncCommand(null, files, true);

        final SyncResults results = cmd.parseOutput(
                "/path/project:\nGetting 3.txt\n\n---- Summary: 0 conflicts, 2 warnings, 0 errors ----\n",
                "Warning - Unable to refresh 1.txt because you have a pending edit.\n"
                        + "Warning - Unable to refresh 2.txt because you have a pending edit.\n"
                        + "Warning - Unable to refresh /path/project/1.txt because you have a pending edit.\n"
                        + "Warning - Unable to refresh /path/project/2.txt because you have a pending edit.\n");

        Assert.assertEquals(2, results.getExceptions().size());
        Assert.assertEquals(
                "Warning - Unable to refresh /path/project/1.txt because you have a pending edit.",
                results.getExceptions().get(0).getMessage());
        Assert.assertEquals(
                "Warning - Unable to refresh /path/project/2.txt because you have a pending edit.",
                results.getExceptions().get(1).getMessage());
    }

    @Test(expected = DollarInPathException.class)
    public void testParseOutput_dollar() {
        SyncCommand cmd = new SyncCommand(null, files, false);
        SyncResults results = cmd.parseOutput("/path/path", "An input validation error occurred: TF10122: The path '$/serverpath' contains a '$' at the beginning of a path component. Remove the '$' and try again.\n");
    }
}
