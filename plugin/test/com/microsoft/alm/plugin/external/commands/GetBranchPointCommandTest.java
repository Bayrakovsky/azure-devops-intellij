// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.intellij.openapi.util.Pair;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

public class GetBranchPointCommandTest extends AbstractCommandTest {
    private static final String BRANCHES = "$/tp/main/my file.txt\t\n"
            + ">> \t$/tp/dev/my file.txt\tBranched from version 120 <<\n"
            + "\t\t$/tp/feature/my file.txt\tBranched from version 130\n"
            + "\t$/tp/release/my file.txt\tBranched from version 125\n"
            + "\t[no permission to read this branch item]\t\n";

    @Test
    public void arguments() {
        assertEquals("branches -noprompt $/tp/dev/my file.txt",
                new GetBranchPointCommand(null, "/work", "$/tp/main/my file.txt", "$/tp/dev/my file.txt").getArgumentBuilder().toString());
    }

    @Test
    public void parentIsMergedToBranch() {
        assertEquals(Pair.create("$/tp/main/my file.txt", 120), find("$/tp/main/my file.txt", "$/tp/dev/my file.txt"));
    }

    @Test
    public void branchIsMergedToParent() {
        assertEquals(Pair.create("$/tp/dev/my file.txt", 130), find("$/tp/feature/my file.txt", "$/tp/dev/my file.txt"));
    }

    @Test
    public void siblingsHaveNoBranchPoint() {
        assertNull(find("$/tp/release/my file.txt", "$/tp/dev/my file.txt"));
    }

    @Test
    public void itemWithoutBranches() {
        assertNull(new GetBranchPointCommand(null, "/work", "$/tp/a.txt", "$/tp/b.txt")
                .parseOutput("TF10101: Item $/tp/b.txt is not used in any branch trees.\n", ""));
    }

    @Test
    public void errorIsThrown() {
        GetBranchPointCommand command = new GetBranchPointCommand(null, "/work", "$/tp/a.txt", "$/tp/b.txt");
        assertThrows(RuntimeException.class, () -> command.parseOutput("", "Unknown host: server\n"));
    }

    private static Pair<String, Integer> find(String source, String target) {
        return new GetBranchPointCommand(null, "/work", source, target).parseOutput(BRANCHES, "");
    }
}
