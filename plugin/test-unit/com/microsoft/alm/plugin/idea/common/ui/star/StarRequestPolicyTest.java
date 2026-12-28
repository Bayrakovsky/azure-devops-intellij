// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.ui.star;

import org.junit.Test;

import java.time.LocalDate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StarRequestPolicyTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 27);

    @Test
    public void shownWhenNothingIsStored() {
        assertTrue(StarRequestPolicy.shouldShow(null, TODAY));
    }

    @Test
    public void notShownAfterDontShowAgain() {
        assertFalse(StarRequestPolicy.shouldShow(StarRequestPolicy.NEVER, TODAY));
    }

    @Test
    public void notShownBeforeTheStoredDate() {
        assertFalse(StarRequestPolicy.shouldShow("2026-12-28", TODAY));
    }

    @Test
    public void shownFromTheStoredDateOn() {
        assertTrue(StarRequestPolicy.shouldShow("2026-12-27", TODAY));
        assertTrue(StarRequestPolicy.shouldShow("2026-11-01", TODAY));
    }

    @Test
    public void notShownWhenTheStoredValueIsBroken() {
        assertFalse(StarRequestPolicy.shouldShow("", TODAY));
        assertFalse(StarRequestPolicy.shouldShow("2026-13-45", TODAY));
        assertFalse(StarRequestPolicy.shouldShow("true", TODAY));
    }

    @Test
    public void closingWithTheCheckboxSelectedMeansNever() {
        assertEquals(StarRequestPolicy.NEVER, StarRequestPolicy.valueAfterClose(false, false, TODAY));
    }

    @Test
    public void closingWithTheCheckboxClearedAllowsAnotherWindowIn30Days() {
        final String stored = StarRequestPolicy.valueAfterClose(false, true, TODAY);

        assertEquals("2027-01-26", stored);
        assertFalse(StarRequestPolicy.shouldShow(stored, TODAY));
        assertFalse(StarRequestPolicy.shouldShow(stored, LocalDate.of(2027, 1, 25)));
        assertTrue(StarRequestPolicy.shouldShow(stored, LocalDate.of(2027, 1, 26)));
    }

    @Test
    public void goingToGitHubMeansNeverWhateverTheCheckboxSays() {
        assertEquals(StarRequestPolicy.NEVER, StarRequestPolicy.valueAfterClose(true, false, TODAY));
        assertEquals(StarRequestPolicy.NEVER, StarRequestPolicy.valueAfterClose(true, true, TODAY));
    }
}
