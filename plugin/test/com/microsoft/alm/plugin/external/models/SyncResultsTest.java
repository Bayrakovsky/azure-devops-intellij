// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.models;

import com.microsoft.alm.plugin.external.exceptions.SyncException;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.Assert.assertEquals;

public class SyncResultsTest {

    @Test
    public void thereAreNoErrors() {
        assertEquals("", new SyncResults().getErrorSummary());
        assertEquals("", createResults(new SyncException("The file is writable", true)).getErrorSummary());
    }

    @Test
    public void everyErrorIsShownOnce() {
        SyncResults results = createResults(
                new SyncException("No access to $/a"), new SyncException("No access to $/a"), new SyncException("No access to $/b"));

        assertEquals("No access to $/a\nNo access to $/b", results.getErrorSummary());
    }

    @Test
    public void longListIsCut() {
        List<SyncException> errors = IntStream.rangeClosed(1, 12)
                .mapToObj(number -> new SyncException("Error " + number))
                .collect(Collectors.toList());

        String summary = createResults(errors.toArray(new SyncException[0])).getErrorSummary();

        assertEquals(11, summary.split("\n").length);
        assertEquals(true, summary.endsWith("Error 10\n... (2)"));
    }

    private static SyncResults createResults(SyncException... exceptions) {
        return new SyncResults(
                false, Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Arrays.asList(exceptions));
    }
}
