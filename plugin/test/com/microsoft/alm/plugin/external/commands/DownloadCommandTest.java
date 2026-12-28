// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.plugin.external.ToolRunner;
import com.microsoft.alm.plugin.external.utils.WorkspaceHelper;
import org.junit.After;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class DownloadCommandTest extends AbstractCommandTest {
    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @After
    public void cleanUp() {
        // One of the tests adds a proxy so let's make sure to remove it here
        WorkspaceHelper.setProxyServer(context.getCollectionURI().toString(), null);
    }

    @Test
    public void testConstructor_nullContext() {
        final DownloadCommand cmd = new DownloadCommand(null, "/path/localfile.txt", 12, "/path2/newfile;12.txt", false);
    }

    @Test
    public void testConstructor_withContext() {
        final DownloadCommand cmd = new DownloadCommand(context, "/path/localfile.txt", 12, "/path2/newfile;12.txt", false);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testConstructor_nullArgs() {
        final DownloadCommand cmd = new DownloadCommand(null, null, 0, null, false);
    }

    @Test
    public void testGetArgumentBuilder_withContext() {
        final DownloadCommand cmd = new DownloadCommand(context, "/path/localfile.txt", 12, "/path2/newfile;12.txt", false);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("print -noprompt -collection:http://server:8080/tfs/defaultcollection ******** /path/localfile.txt -version:12", builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_withProxy() {
        WorkspaceHelper.setProxyServer(context.getCollectionURI().toString(), "http://proxy:8888");
        final DownloadCommand cmd = new DownloadCommand(context, "/path/localfile.txt", 12, "/path2/newfile;12.txt", false);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("print -noprompt -collection:http://server:8080/tfs/defaultcollection ******** -proxy:http://proxy:8888 /path/localfile.txt -version:12", builder.toString());
    }

    @Test
    public void testGetArgumentBuilder_nullContext() {
        final DownloadCommand cmd = new DownloadCommand(null, "/path/localfile.txt", 12, "/path2/newfile;12.txt", false);
        final ToolRunner.ArgumentBuilder builder = cmd.getArgumentBuilder();
        Assert.assertEquals("print -noprompt /path/localfile.txt -version:12", builder.toString());
    }

    /** Neither the encoding nor the line endings of a file may be changed, and it may be a binary one. */
    @Test
    public void contentIsSavedAsIs() throws IOException {
        Path file = temporaryFolder.getRoot().toPath().resolve("content");

        try (FakeTf ignored = new FakeTf(temporaryFolder.getRoot(), "printf '\\377\\376\\000a\\r\\nb\\nc'")) {
            new DownloadCommand(context, "$/project/file.txt", 12, file.toString(), true).runSynchronously();
        }

        Assert.assertArrayEquals(new byte[]{(byte) 0xff, (byte) 0xfe, 0, 'a', '\r', '\n', 'b', '\n', 'c'}, Files.readAllBytes(file));
    }

    /** Old versions of TF print it if they can't send the telemetry. */
    @Test
    public void warningOfToolIsNotPartOfContent() throws IOException {
        Path file = temporaryFolder.getRoot().toPath().resolve("content");

        try (FakeTf ignored = new FakeTf(temporaryFolder.getRoot(),
                "printf 'WARN -- Unable to construct Telemetry Client\\nWARN is a text\\n'")) {
            new DownloadCommand(context, "$/project/file.txt", 12, file.toString(), true).runSynchronously();
        }

        Assert.assertEquals("WARN is a text\n", new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }

    @Test
    public void missingFileIsEmpty() throws IOException {
        Path file = temporaryFolder.getRoot().toPath().resolve("content");

        try (FakeTf ignored = new FakeTf(temporaryFolder.getRoot(), "echo 'The help of the command'\n"
                + "echo 'An argument error occurred: The specified file does not exist at the specified version.' >&2\nexit 100")) {
            new DownloadCommand(context, "$/project/file.txt", 12, file.toString(), true).runSynchronously();
        }

        Assert.assertEquals(0, Files.size(file));
    }

    @Test
    public void reasonOfFailureIsShown() throws IOException {
        Path file = temporaryFolder.getRoot().toPath().resolve("content");

        try (FakeTf ignored = new FakeTf(temporaryFolder.getRoot(), "echo 'Unknown host: server' >&2\nexit 100")) {
            DownloadCommand command = new DownloadCommand(context, "$/project/file.txt", 12, file.toString(), true);
            RuntimeException error = Assert.assertThrows(RuntimeException.class, command::runSynchronously);
            Assert.assertEquals("Unknown host: server\n", error.getMessage());
        }

        Assert.assertFalse(Files.exists(file));
    }
}
