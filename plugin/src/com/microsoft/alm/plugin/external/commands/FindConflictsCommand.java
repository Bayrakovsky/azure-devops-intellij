// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.google.common.collect.ImmutableMap;
import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.ToolRunner;
import com.microsoft.alm.plugin.external.models.Conflict;
import com.microsoft.alm.plugin.external.models.ConflictResults;
import org.apache.commons.lang.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * This command finds conflicts existing in the workspace and previewing them
 * <p/>
 * tf resolve [itemspec]
 * [/auto:(AutoMerge|TakeTheirs|KeepYours|OverwriteLocal|DeleteConflict|KeepYoursRenameTheirs)]
 * [/preview] [(/overridetype:overridetype | /converttotype:converttype] [/recursive] [/newname:path] [/noprompt] [/login:username, [password]]
 */
public class FindConflictsCommand extends Command<ConflictResults> {
    // The client 14.135.3 describes a conflict with one of these texts. All the others are conflicts of the content.
    private static final Map<String, Conflict.ConflictType> TYPES = ImmutableMap.<String, Conflict.ConflictType>builder()
            .put("The item name has changed", Conflict.ConflictType.RENAME)
            .put("The item name and content have changed", Conflict.ConflictType.NAME_AND_CONTENT)
            .put("The item name, content and encoding have changed", Conflict.ConflictType.NAME_AND_CONTENT)
            .put("The source and target both have changes", Conflict.ConflictType.MERGE)
            // Two different files with the same name were added to the source and to the target
            .put("The item content has changes", Conflict.ConflictType.MERGE)
            .put("The item has already been deleted", Conflict.ConflictType.DELETE)
            .put("The item has been renamed on the server", Conflict.ConflictType.DELETE)
            // It was deleted here
            .put("The item has changed on the server", Conflict.ConflictType.DELETE)
            .put("The item has been deleted in the source branch", Conflict.ConflictType.DELETE)
            .put("The item was deleted in both the source and target branches", Conflict.ConflictType.DELETE)
            .put("The item has been deleted in the target branch", Conflict.ConflictType.DELETE_TARGET)
            .put("Local file is writable", Conflict.ConflictType.WRITABLE)
            .put("A writable file by the same name exists locally", Conflict.ConflictType.WRITABLE)
            .build();

    // This text contains the path again, so there may be another colon: file.txt: Local file C:\path\file.txt is writable
    private static final Pattern WRITABLE_CONFLICT_PATTERN = Pattern.compile("(.+?): Local file .+ is writable");

    private final String basePath;
    private final String workingFolder;
    private String errorOutput = StringUtils.EMPTY;

    public FindConflictsCommand(final ServerContext context, final String basePath) {
        this(context, null, basePath);
    }

    public FindConflictsCommand(final ServerContext context, final String workingFolder, final String basePath) {
        super("resolve", context);
        ArgumentHelper.checkNotNull(basePath, "basePath");
        this.basePath = basePath;
        this.workingFolder = workingFolder;
    }

    @Override
    public ToolRunner.ArgumentBuilder getArgumentBuilder() {
        ToolRunner.ArgumentBuilder builder = super.getArgumentBuilder()
                .setWorkingDirectory(workingFolder);
        builder.add(basePath);
        builder.addSwitch("recursive");
        builder.addSwitch("preview");
        return builder;
    }

    /**
     * Outputs the conflicts found in the workspace in the following format:
     * <p/>
     * tfsTest_01/addFold/testHere2: The item content has changed
     * tfsTest_01/TestAdd.txt: The item content has changed
     *
     * @param stdout
     * @param stderr
     * @return
     */
    @Override
    public ConflictResults parseOutput(final String stdout, final String stderr) {
        errorOutput = stderr;
        final List<Conflict> conflicts = new ArrayList<Conflict>();
        final String[] lines = getLines(stderr);

        for (final String line : lines) {
            final Matcher writableConflict = WRITABLE_CONFLICT_PATTERN.matcher(line);
            if (writableConflict.matches()) {
                conflicts.add(createConflict(writableConflict.group(1), Conflict.ConflictType.WRITABLE));
                continue;
            }

            // find last use of colon because it can be included in the file path (i.e. C:\\Users\\user\\tfvc\\file.txt: The item content has changed)
            final int index = line.lastIndexOf(":");
            if (index != -1) {
                conflicts.add(createConflict(line.substring(0, index),
                        TYPES.getOrDefault(line.substring(index + 1).trim(), Conflict.ConflictType.CONTENT)));
            }
        }

        return new ConflictResults(conflicts);
    }

    private Conflict createConflict(final String path, final Conflict.ConflictType type) {
        return new Conflict(getFullPath(path, workingFolder), type);
    }

    /**
     * Override return code in the cases where partial success (1) was seen
     * This occurs in the case where resolve is in preview and not completed
     *
     * @param returnCode
     * @return
     */
    @Override
    public int interpretReturnCode(final int returnCode) {
        if (returnCode != 0 && returnCode != 1) {
            // There are no conflicts in the output but the reason why they weren't found
            throwIfError(errorOutput);
        }

        return returnCode == 1 ? 0 : returnCode;
    }
}
