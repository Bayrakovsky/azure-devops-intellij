// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.ui.star;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Decides when the "star on GitHub" window may be shown. Has no IDE dependencies, so it is covered by plain unit tests.
 * <p>
 * The stored value is absent until the window is shown for the first time. After that it is either {@link #NEVER} or
 * the first date (ISO-8601) on which the window may be shown again.
 */
final class StarRequestPolicy {
    static final String NEVER = "never";
    static final int ASK_AGAIN_AFTER_DAYS = 30;

    private StarRequestPolicy() {
    }

    static boolean shouldShow(@Nullable final String storedValue, @NotNull final LocalDate today) {
        if (storedValue == null) {
            return true;
        }

        try {
            return !today.isBefore(LocalDate.parse(storedValue));
        } catch (final DateTimeParseException e) {
            // NEVER, or a value we do not understand: staying quiet is better than asking twice.
            return false;
        }
    }

    /**
     * @param starred  the user followed the link to the repository, so there is nothing left to ask for.
     * @param askAgain the user cleared the "Don't show again" checkbox.
     * @return the value to store when the window is closed.
     */
    @NotNull
    static String valueAfterClose(final boolean starred, final boolean askAgain, @NotNull final LocalDate today) {
        return askAgain && !starred ? today.plusDays(ASK_AGAIN_AFTER_DAYS).toString() : NEVER;
    }
}
