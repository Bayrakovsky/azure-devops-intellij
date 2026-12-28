// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.models;

import com.microsoft.alm.plugin.external.exceptions.SyncException;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Model for the results from the sync command
 */
public class SyncResults {
    private static final int MAX_ERRORS_IN_SUMMARY = 10;

    private final boolean conflictsExist;
    private final List<String> updatedFiles;
    private final List<String> newFiles;
    private final List<String> deletedFiles;
    private final List<String> mergedFiles;
    private final List<SyncException> exceptions;

    /**
     * Constructor for when all files are up-to-date
     */
    public SyncResults() {
        this(false, Collections.<String>emptyList(), Collections.<String>emptyList(),
                Collections.<String>emptyList(), Collections.<SyncException>emptyList());
    }

    public SyncResults(final boolean conflictsExist, final List<String> updatedFiles, final List<String> newFiles,
                       final List<String> deletedFiles, final List<SyncException> exceptions) {
        this(conflictsExist, updatedFiles, newFiles, deletedFiles, Collections.<String>emptyList(), exceptions);
    }

    public SyncResults(final boolean conflictsExist, final List<String> updatedFiles, final List<String> newFiles,
                       final List<String> deletedFiles, final List<String> mergedFiles, final List<SyncException> exceptions) {
        this.conflictsExist = conflictsExist;
        this.updatedFiles = Collections.unmodifiableList(updatedFiles);
        this.newFiles = Collections.unmodifiableList(newFiles);
        this.deletedFiles = Collections.unmodifiableList(deletedFiles);
        this.mergedFiles = Collections.unmodifiableList(mergedFiles);
        this.exceptions = Collections.unmodifiableList(exceptions);
    }

    /**
     * The client resolves simple conflicts itself, so there may be nothing left for the user.
     */
    public boolean doConflictsExists() {
        return conflictsExist;
    }

    public List<String> getNewFiles() {
        return newFiles;
    }

    public List<String> getUpdatedFiles() {
        return updatedFiles;
    }

    public List<String> getDeletedFiles() {
        return deletedFiles;
    }

    /**
     * @return the files with conflicts that the client has resolved itself
     */
    public List<String> getMergedFiles() {
        return mergedFiles;
    }

    public List<SyncException> getExceptions() {
        return exceptions;
    }

    /**
     * Describes the errors of the operation, one per line. Warnings are left out.
     *
     * @return an empty string if there were no errors
     */
    public String getErrorSummary() {
        final List<String> errors = exceptions.stream()
                .filter(e -> !e.isWarning())
                .map(SyncException::getMessage)
                .distinct()
                .collect(Collectors.toList());
        final String summary = errors.stream().limit(MAX_ERRORS_IN_SUMMARY).collect(Collectors.joining("\n"));
        return errors.size() <= MAX_ERRORS_IN_SUMMARY
                ? summary
                : summary + "\n... (" + (errors.size() - MAX_ERRORS_IN_SUMMARY) + ")";
    }
}
