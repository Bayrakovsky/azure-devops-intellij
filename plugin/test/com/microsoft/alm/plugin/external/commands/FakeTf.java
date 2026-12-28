// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.intellij.openapi.util.SystemInfo;
import com.microsoft.alm.plugin.external.ToolRunnerCache;
import com.microsoft.alm.plugin.external.tools.TfTool;
import org.junit.Assume;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Replaces the TF command line client with a shell script, so the whole way of a command to the process can be tested.
 * The script gets the command line with {@code read -r line}, as the real client does when it's started with "@".
 */
public class FakeTf implements AutoCloseable {
    private final Path directory;
    private final MockedStatic<TfTool> tfToolStatic;

    public FakeTf(File directory, String script) throws IOException {
        Assume.assumeFalse("The tool is a shell script", SystemInfo.isWindows);
        this.directory = directory.toPath();
        Path tool = this.directory.resolve("tf");
        Files.write(tool, ("#!/bin/sh\nread -r line\n" + script + "\n").getBytes(StandardCharsets.UTF_8));
        Assume.assumeTrue(tool.toFile().setExecutable(true));

        tfToolStatic = Mockito.mockStatic(TfTool.class);
        tfToolStatic.when(TfTool::getValidLocation).thenReturn(tool.toString());
        tfToolStatic.when(TfTool::getToolVersion).thenReturn(TfTool.TF_MIN_VERSION);
    }

    /** Reads a file the script has created in its working directory. */
    public String read(String fileName) throws IOException {
        return new String(Files.readAllBytes(directory.resolve(fileName)), StandardCharsets.UTF_8);
    }

    @Override
    public void close() {
        ToolRunnerCache.tearDown();
        tfToolStatic.close();
    }
}
