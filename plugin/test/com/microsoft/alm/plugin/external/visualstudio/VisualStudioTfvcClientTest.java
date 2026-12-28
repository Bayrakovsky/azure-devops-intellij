// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.visualstudio;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public class VisualStudioTfvcClientTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private Path programFiles;
    private Path programFilesX86;

    @Before
    public void setUp() throws IOException {
        programFiles = folder.newFolder("Program Files").toPath();
        programFilesX86 = folder.newFolder("Program Files (x86)").toPath();
    }

    @Test
    public void nothingIsInstalled() {
        Assert.assertNull(detect());
    }

    @Test
    public void newestVersionIsPreferred() throws IOException {
        Path vs2017 = install(programFilesX86, "2017", "Enterprise");
        Assert.assertEquals(vs2017, detect());

        Path vs2019 = install(programFilesX86, "2019", "Community");
        Assert.assertEquals(vs2019, detect());

        Path vs2022 = install(programFiles, "2022", "Professional");
        Assert.assertEquals(vs2022, detect());

        Path vs2026 = install(programFiles, "18", "Community");
        Assert.assertEquals(vs2026, detect());
    }

    @Test
    public void installationWithoutTeamExplorerIsSkipped() throws IOException {
        Files.createDirectories(programFiles.resolve("Microsoft Visual Studio/2022/Enterprise"));
        Path vs2022 = install(programFiles, "2022", "Community");
        Assert.assertEquals(vs2022, detect());
    }

    private Path detect() {
        return VisualStudioTfvcClient.detectClientPath(Arrays.asList(programFiles, programFilesX86));
    }

    private static Path install(Path programFiles, String version, String edition) throws IOException {
        Path client = programFiles.resolve("Microsoft Visual Studio").resolve(version).resolve(edition)
                .resolve(VisualStudioTfvcClient.TF_EXE_PATH_RELATIVE_TO_EDITION_ROOT);
        Files.createDirectories(client.getParent());
        return Files.createFile(client);
    }
}
