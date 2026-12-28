// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.plugin.external.ToolRunner;
import com.microsoft.tfs.model.connector.TfvcRenameResult;
import org.junit.Assert;
import org.junit.Test;

import java.util.Collections;

public class RenameCommandTest extends AbstractCommandTest {
    public static final String OLD_NAME = "/path/to/file/nameOld";
    public static final String NEW_NAME = "/path/to/file/nameNew";

    @Test
    public void testConstructor_nullContext() {
        final RenameCommand cmd = new RenameCommand(null, OLD_NAME, NEW_NAME);
    }

    @Test
    public void testConstructor_withContext() {
        final RenameCommand cmd = new RenameCommand(context, OLD_NAME, NEW_NAME);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testConstructor_nullOldFile() {
        // file names can't be null
        final RenameCommand cmd = new RenameCommand(null, null, NEW_NAME);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testConstructor_nullNewFile() {
        // file names can't be null
        final RenameCommand cmd = new RenameCommand(null, OLD_NAME, null);
    }

    @Test
    public void testGetArgumentBuilder_withContext() {
        final RenameCommand cmd = new RenameCommand(context, OLD_NAME, NEW_NAME);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals(String.format("rename -noprompt -collection:http://server:8080/tfs/defaultcollection ******** %s %s", OLD_NAME, NEW_NAME), builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_nullContext() {
        final RenameCommand cmd = new RenameCommand(null, OLD_NAME, NEW_NAME);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals(String.format("rename -noprompt %s %s", OLD_NAME, NEW_NAME), builder.toString());
    }

    @Test
    public void itemsRenamedMeanSuccess() {
        final RenameCommand cmd = new RenameCommand(null, OLD_NAME, NEW_NAME);

        final TfvcRenameResult result = cmd.parseOutput("/path/to/file:\nnameNew\n", "");

        Assert.assertEquals(new TfvcRenameResult(true, false, Collections.emptyList()), result);
        Assert.assertEquals(0, cmd.interpretReturnCode(0));
    }

    @Test
    public void itemUnknownToTfvcIsNotAnError() {
        final RenameCommand cmd = new RenameCommand(null, OLD_NAME, NEW_NAME);

        final TfvcRenameResult result = cmd.parseOutput(
                "",
                "The item /path/to/file/nameOld could not be found in your workspace, "
                        + "or you do not have permission to access it.\n");

        Assert.assertEquals(new TfvcRenameResult(false, true, Collections.emptyList()), result);
        // the exit code only repeats what is already known
        Assert.assertEquals(0, cmd.interpretReturnCode(100));
    }

    @Test
    public void reasonOfTheFailureIsReturned() {
        final RenameCommand cmd = new RenameCommand(null, OLD_NAME, NEW_NAME);

        final TfvcRenameResult result = cmd.parseOutput("", "TF14060: The item is locked.\n");

        Assert.assertEquals(
                new TfvcRenameResult(false, false, Collections.singletonList("TF14060: The item is locked.")),
                result);
        Assert.assertEquals(0, cmd.interpretReturnCode(100));
    }

    @Test
    public void failureWithoutAReasonIsReportedByTheExitCode() {
        final RenameCommand cmd = new RenameCommand(null, OLD_NAME, NEW_NAME);

        cmd.parseOutput("", "");

        Assert.assertEquals(100, cmd.interpretReturnCode(100));
    }
}
