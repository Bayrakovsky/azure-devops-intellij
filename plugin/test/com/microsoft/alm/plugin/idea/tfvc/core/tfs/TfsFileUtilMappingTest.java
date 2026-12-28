// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core.tfs;

import com.microsoft.alm.plugin.external.models.Workspace;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class TfsFileUtilMappingTest {
    /** Only the direct children of the project folder are mapped, and one of its folders is mapped completely. */
    private static final List<Workspace.Mapping> ONE_LEVEL = Arrays.asList(
            new Workspace.Mapping("$/project/*", "/workspace/project", false),
            new Workspace.Mapping("$/project/full", "/workspace/project/full", false));

    private static final List<Workspace.Mapping> COLLECTION_ONE_LEVEL = Collections.singletonList(
            new Workspace.Mapping("$/*", "/workspace", false));

    @Test
    public void localPathOfOneLevelMapping() {
        assertLocalPath("/workspace/project", ONE_LEVEL, "$/project");
        assertLocalPath("/workspace/project/file.txt", ONE_LEVEL, "$/project/file.txt");
        assertLocalPath("/workspace/project/full/folder/file.txt", ONE_LEVEL, "$/project/full/folder/file.txt");
        assertLocalPath("/workspace/project", COLLECTION_ONE_LEVEL, "$/project");
    }

    @Test
    public void itemsBelowOneLevelMappingHaveNoLocalPath() {
        assertLocalPath(null, ONE_LEVEL, "$/project/other/file.txt");
        assertLocalPath(null, COLLECTION_ONE_LEVEL, "$/project/file.txt");
    }

    @Test
    public void serverPathOfOneLevelMapping() {
        assertServerPath("$/project", ONE_LEVEL, "/workspace/project");
        assertServerPath("$/project/file.txt", ONE_LEVEL, "/workspace/project/file.txt");
        assertServerPath("$/project/full/folder/file.txt", ONE_LEVEL, "/workspace/project/full/folder/file.txt");
        assertServerPath("$/project", COLLECTION_ONE_LEVEL, "/workspace/project");
    }

    @Test
    public void itemsBelowOneLevelMappingHaveNoServerPath() {
        assertServerPath(null, ONE_LEVEL, "/workspace/project/other/file.txt");
        assertServerPath(null, COLLECTION_ONE_LEVEL, "/workspace/project/file.txt");
    }

    @Test
    public void closestMappingIsUsed() {
        final List<Workspace.Mapping> mappings = Arrays.asList(
                new Workspace.Mapping("$/project", "/workspace/project", false),
                new Workspace.Mapping("$/project/main", "/workspace/main", false),
                new Workspace.Mapping("$/project/cloaked", "", true));

        assertLocalPath("/workspace/project/file.txt", mappings, "$/project/file.txt");
        assertLocalPath("/workspace/main/file.txt", mappings, "$/project/main/file.txt");
        assertLocalPath(null, mappings, "$/project/cloaked/file.txt");
        assertServerPath("$/project/file.txt", mappings, "/workspace/project/file.txt");
        assertServerPath("$/project/main/file.txt", mappings, "/workspace/main/file.txt");
        assertServerPath(null, mappings, "/workspace/project/cloaked/file.txt");
        assertServerPath(null, mappings, "/other/file.txt");
    }

    private static void assertLocalPath(final String expected, final List<Workspace.Mapping> mappings, final String serverPath) {
        assertPath(expected, TfsFileUtil.translateServerItemToLocalItem(mappings, serverPath));
    }

    private static void assertServerPath(final String expected, final List<Workspace.Mapping> mappings, final String localPath) {
        assertPath(expected, TfsFileUtil.translateLocalItemToServerItem(localPath, mappings));
    }

    private static void assertPath(final String expected, final String actual) {
        if (expected == null) {
            assertNull(actual);
        } else {
            assertEquals(expected, actual);
        }
    }
}
