// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.ToolRunner;
import com.microsoft.tfs.model.connector.TfvcRenameResult;
import org.apache.commons.lang.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * This command renames or moves a file
 * <p/>
 * tf rename [/lock:(none|checkout|checkin)] [/login:username,[password]] olditem newitem
 */
public class RenameCommand extends Command<TfvcRenameResult> {
    private static final Pattern ITEM_NOT_FOUND_PATTERN = Pattern.compile(
            "^(The item .*? could not be found|No matching items found in .*?) in your workspace, "
                    + "or you do not have permission to access (it|them)\\.$");

    private final String oldName;
    private final String newName;

    private boolean isFailureExplained;

    public RenameCommand(final ServerContext context, final String oldName, final String newName) {
        super("rename", context);
        ArgumentHelper.checkNotEmptyString(oldName, "oldName");
        ArgumentHelper.checkNotEmptyString(newName, "newName");

        this.oldName = oldName;
        this.newName = newName;
    }

    @Override
    public ToolRunner.ArgumentBuilder getArgumentBuilder() {
        ToolRunner.ArgumentBuilder builder = super.getArgumentBuilder();

        builder.add(oldName);
        builder.add(newName);

        return builder;
    }

    /**
     * Only the errors are of interest here: stdout lists the items renamed.
     * <p>
     * Example stderr:<br>
     * <pre>{@code The item /path/file.txt could not be found in your workspace, or you do not have permission to access it.}</pre>
     */
    @Override
    public TfvcRenameResult parseOutput(final String stdout, final String stderr) {
        boolean isSourceNotFound = false;
        final List<String> errorMessages = new ArrayList<>();
        for (final String line : getLines(stderr)) {
            if (StringUtils.isBlank(line)) {
                continue;
            }

            if (ITEM_NOT_FOUND_PATTERN.matcher(line).matches()) {
                isSourceNotFound = true;
            } else {
                errorMessages.add(line);
            }
        }

        isFailureExplained = isSourceNotFound || !errorMessages.isEmpty();
        return new TfvcRenameResult(!isFailureExplained, isSourceNotFound, errorMessages);
    }

    /**
     * Called after {@link #parseOutput(String, String)}: a bad exit code is a problem of its own only if the output
     * doesn't explain it.
     */
    @Override
    public int interpretReturnCode(final int returnCode) {
        return isFailureExplained ? 0 : returnCode;
    }
}
