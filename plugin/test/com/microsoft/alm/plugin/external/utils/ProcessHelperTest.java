// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.utils;

import com.intellij.openapi.util.SystemInfo;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ProcessHelperTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private File toolDirectory;

    @Before
    public void setUp() throws IOException {
        Assume.assumeFalse("The tool is a shell script", SystemInfo.isWindows);
        toolDirectory = temporaryFolder.newFolder("tool directory").getCanonicalFile();
    }

    /**
     * tf prints directories relative to its working directory. It's never a parent of the directory of tf itself, so
     * all the printed paths are absolute, no matter how the IDE was started.
     */
    @Test
    public void toolWorksInItsOwnDirectoryByDefault() throws Exception {
        assertEquals(toolDirectory.getPath(), run(null, "pwd -P"));
        assertEquals(toolDirectory.getPath(), run("", "pwd -P"));
        assertEquals(toolDirectory.getPath(), ProcessHelper.getWorkingDirectory("", new File(toolDirectory, "tf").getPath()));
    }

    @Test
    public void requestedWorkingDirectoryIsUsed() throws Exception {
        File workingDirectory = temporaryFolder.newFolder("working directory").getCanonicalFile();

        assertEquals(workingDirectory.getPath(), run(workingDirectory.getPath(), "pwd -P"));
    }

    /** Java 18 and later ignores file.encoding for the standard streams. */
    @Test
    public void toolPrintsInUtf8() throws Exception {
        String arguments = run(null, "echo \"$TF_ADDITIONAL_JAVA_ARGS\"");

        assertTrue(arguments, arguments.contains("-Dfile.encoding=utf-8"));
        assertTrue(arguments, arguments.contains("-Dstdout.encoding=utf-8"));
        assertTrue(arguments, arguments.contains("-Dstderr.encoding=utf-8"));
    }

    /** Java 24 and later refuses an XML answer of the server with more than 100,000 escaped characters. */
    @Test
    public void toolReadsXmlWithManyEntities() throws Exception {
        String arguments = run(null, "echo \"$TF_ADDITIONAL_JAVA_ARGS\"");

        assertTrue(arguments, arguments.contains("-Djdk.xml.maxGeneralEntitySizeLimit=0"));
        assertTrue(arguments, arguments.contains("-Djdk.xml.totalEntitySizeLimit=0"));
    }

    private String run(String workingDirectory, String command) throws Exception {
        File tool = new File(toolDirectory, "tf");
        Files.write(tool.toPath(), ("#!/bin/sh\n" + command + "\n").getBytes(StandardCharsets.UTF_8));
        assertTrue(tool.setExecutable(true));

        Process process = ProcessHelper.startProcess(workingDirectory, Collections.singletonList(tool.getPath()));
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor());
        return output.trim();
    }
}
