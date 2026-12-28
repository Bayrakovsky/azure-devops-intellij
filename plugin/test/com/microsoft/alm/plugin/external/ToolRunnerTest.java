// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * TF splits a line of its standard input at spaces and tabs outside of double quotes.
 */
public class ToolRunnerTest {
    @Test
    public void simpleArgumentIsPassedAsIs() {
        assertEquals("/path/file.txt", ToolRunner.escapeArgument("/path/file.txt"));
    }

    @Test
    public void whitespaceIsQuoted() {
        assertEquals("\"/path/my file.txt\"", ToolRunner.escapeArgument("/path/my file.txt"));
        assertEquals("\"-comment:a\tb\"", ToolRunner.escapeArgument("-comment:a\tb"));
    }

    /** Outside of quotes TF would drop them, e.g. in a password. */
    @Test
    public void quotesAreRepeatedAndQuoted() {
        assertEquals("\"-login:user,pass\"\"word\"", ToolRunner.escapeArgument("-login:user,pass\"word"));
        assertEquals("\"-comment:say \"\"hi\"\"\"", ToolRunner.escapeArgument("-comment:say \"hi\""));
    }

    /** The rest of the argument would be another command. */
    @Test
    public void newLinesAreReplaced() {
        assertEquals("\"-comment:first second third fourth\"",
                ToolRunner.escapeArgument("-comment:first\nsecond\r\nthird\rfourth"));
    }
}
