// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.exceptions.TeamServicesException;
import com.microsoft.alm.plugin.external.ToolRunner;
import org.apache.commons.lang.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * This command  checks in files into TFVC
 * <p/>
 * checkin [/all] [/author:<value>] [/comment:<value>|@valuefile] [/notes:"note"="value"[;"note2"="value2"[;...]]|@notefile]
 * [/override:<value>|@valuefile] [/recursive] [/validate] [/bypass] [/force] [/noautoresolve] [/associate:<workItemID>[,<workItemID>...]]
 * [/resolve:<workItemID>[,<workItemID>...]] [/saved] [<itemSpec>...]
 */
public class CheckinCommand extends Command<String> {
    public static final Logger logger = LoggerFactory.getLogger(CheckinCommand.class);

    private static final String CHECKIN_LINE_PREFIX = "Checking in";
    private static final String CHECKIN_FAILED_MSG = "No files checked in";
    private static final Pattern CHANGESET_PATTERN = Pattern.compile("^Changeset #(\\d+) checked in", Pattern.MULTILINE);

    private final List<String> files;
    private final String comment;
    private final List<Integer> workItemsToAssociate;

    /** File with the comment, if it can't be a part of the command line. */
    @Nullable
    private Path commentFile;
    private boolean isChangesetCreated;

    public CheckinCommand(final ServerContext context, final List<String> files, final String comment, final List<Integer> workItemsToAssociate) {
        super("checkin", context);
        ArgumentHelper.checkNotNullOrEmpty(files, "files");
        this.files = files;
        this.comment = comment;
        this.workItemsToAssociate = workItemsToAssociate;
    }

    @Override
    public ToolRunner.ArgumentBuilder getArgumentBuilder() {
        ToolRunner.ArgumentBuilder builder = super.getArgumentBuilder();
        for (final String file : files) {
            builder.add(file);
        }
        if (StringUtils.isNotEmpty(comment)) {
            builder.addSwitch("comment", commentFile == null ? comment : "@" + commentFile);
        }
        if (workItemsToAssociate != null && workItemsToAssociate.size() > 0) {
            builder.addSwitch("associate", getAssociatedWorkItems());
        }
        return builder;
    }

    /**
     * A command is a single line, and a comment starting with "@" is the name of a file with the comment. So a comment
     * with several lines, or with "@" at its start, has to be passed in such a file.
     */
    @Override
    public String runSynchronously() {
        if (!StringUtils.containsAny(comment, "\r\n") && !StringUtils.startsWith(comment, "@")) {
            return super.runSynchronously();
        }

        try {
            commentFile = Files.createTempFile("tf-comment", ".txt");
            Files.write(commentFile, comment.getBytes(StandardCharsets.UTF_8));
            return super.runSynchronously();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteCommentFile();
        }
    }

    private void deleteCommentFile() {
        if (commentFile != null) {
            try {
                Files.deleteIfExists(commentFile);
            } catch (final IOException e) {
                logger.warn("Failed to delete the file with the comment", e);
            }
            commentFile = null;
        }
    }

    private String getAssociatedWorkItems() {
        final StringBuilder sb = new StringBuilder();
        for (Integer i : workItemsToAssociate) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(i.toString());
        }
        return sb.toString();
    }

    /**
     * Returns the files that were added
     * <p/>
     * Output example for success:
     * /Users/leantk/tfvc-tfs/tfsTest_01/addFold:
     * Checking in edit: testHere.txt
     * <p/>
     * /Users/leantk/tfvc-tfs/tfsTest_01:
     * Checking in edit: test3.txt
     * Checking in edit: TestAdd.txt
     * <p/>
     * Changeset #20 checked in.
     * <p/>
     * Output example for failure:
     * <p/>
     * /Users/leantk/tfvc-tfs/tfsTest_01:
     * Checking in edit: test3.txt
     * Checking in edit: TestAdd.txt
     * Unable to perform operation on $/tfsTest_01/TestAdd.txt. The item $/tfsTest_01/TestAdd.txt is locked in workspace new;Leah Antkiewicz.
     * No files checked in.
     * <p/>
     * No files checked in.
     */
    @Override
    public String parseOutput(final String stdout, final String stderr) {
        final Matcher changeset = CHANGESET_PATTERN.matcher(stdout);
        if (changeset.find()) {
            isChangesetCreated = true;
            if (StringUtils.isNotBlank(stderr)) {
                // e.g. the work items couldn't be linked to the changeset
                logger.warn("Changeset {} is created with problems:\n{}", changeset.group(1), stderr);
            }
            return changeset.group(1);
        }

        // The reason of a failure has no special format, so it's everything that isn't expected in a usual output
        final Set<String> errorMessage = new LinkedHashSet<>();
        for (final String output : new String[]{stdout, stderr}) {
            for (final String line : getLines(output)) {
                if (!isOutputLineExpected(line, new String[]{CHECKIN_LINE_PREFIX, CHECKIN_FAILED_MSG}, true)) {
                    errorMessage.add(line);
                }
            }
        }

        if (!errorMessage.isEmpty()) {
            throw new RuntimeException(StringUtils.join(errorMessage, "\n"));
        }

        if (StringUtils.isNotEmpty(stderr)) {
            logger.warn("Check-in failed without a reason. Its output:\n{}", stdout);
            throw new TeamServicesException(TeamServicesException.KEY_ERROR_UNKNOWN);
        }

        return StringUtils.EMPTY;
    }

    @Override
    public int interpretReturnCode(final int returnCode) {
        // The code isn't zero if something has failed after the changeset was created
        return isChangesetCreated ? 0 : returnCode;
    }
}
