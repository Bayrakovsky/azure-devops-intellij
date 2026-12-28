// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.ToolRunner;
import org.apache.commons.lang.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * This command  undoes the changes to the files passed in.
 * It returns a list of all files undone.
 */
public class UndoCommand extends Command<List<String>> {
    public static final Logger logger = LoggerFactory.getLogger(UndoCommand.class);

    /** Examples: "Undoing edit: 1.txt", "Undoing rename, edit: 1.txt". */
    private static final Pattern UNDONE_FILE_PATTERN = Pattern.compile("^Undoing [^:]+: (.*)$");
    private static final String NO_PENDING_CHANGES_WERE_FOUND = "No pending changes were found for ";

    private final List<String> files;

    public UndoCommand(final ServerContext context, final List<String> files) {
        super("undo", context);
        ArgumentHelper.checkNotNullOrEmpty(files, "files");
        this.files = files;
    }

    @Override
    public ToolRunner.ArgumentBuilder getArgumentBuilder() {
        ToolRunner.ArgumentBuilder builder = super.getArgumentBuilder();
        for (final String file : files) {
            builder.add(file);
        }
        return builder;
    }

    @Override
    protected boolean shouldThrowBadExitCode() {
        // This command shouldn't throw on bad exit code since it will return non-zero code even in non-fatal conditions
        // (e.g. when there was nothing to undo which is mostly fine).
        return false;
    }

    /**
     * Returns the files that were undone
     * <p/>
     * Output example:
     * /path/path:
     * Undoing edit: file1.java
     * No pending changes were found for /path/path/file2.java.
     * <p/>
     */
    @Override
    public List<String> parseOutput(final String stdout, final String stderr) {
        final List<String> errors = new ArrayList<>();
        for (final String line : getLines(stderr)) {
            // No pending changes isn't an error: we'll just return empty list for this case.
            if (line.startsWith(NO_PENDING_CHANGES_WERE_FOUND)) {
                logger.warn(line);
            } else if (StringUtils.isNotEmpty(line)) {
                errors.add(line);
            }
        }

        if (!errors.isEmpty()) {
            throw new RuntimeException(StringUtils.join(errors, "\n"));
        }

        final List<String> filesUndone = new ArrayList<>();

        // parse output for directory paths and file names to combine
        String path = StringUtils.EMPTY;
        for (final String line : getLines(stdout)) {
            final Matcher undoneFile = UNDONE_FILE_PATTERN.matcher(line);
            if (undoneFile.matches()) {
                filesUndone.add(getFilePath(path, undoneFile.group(1), StringUtils.EMPTY));
            } else if (isFolderLine(line)) {
                path = line;
            }
        }

        return filesUndone;
    }
}
