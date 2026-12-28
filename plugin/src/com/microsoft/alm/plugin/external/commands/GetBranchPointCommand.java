// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.intellij.openapi.util.Pair;
import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.ToolRunner;
import org.apache.commons.lang.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * This command finds the version two branches have in common, if one of them was created from the other one.
 * The result is the path and the changeset of the original item, or null if there is no such relation.
 * <p/>
 * branches [/version:versionspec] itemspec
 */
public class GetBranchPointCommand extends Command<Pair<String, Integer>> {
    private static final Pattern BRANCH_PATTERN =
            Pattern.compile("^(?:>> )?(\\t*)(\\$/.*?)\\s*(?:Branched from version (\\d+))?(?: <<)?$");

    private final String workingFolder;
    private final String source;
    private final String target;

    public GetBranchPointCommand(final ServerContext context, final String workingFolder, final String source, final String target) {
        super("branches", context);
        ArgumentHelper.checkNotEmptyString(source, "source");
        ArgumentHelper.checkNotEmptyString(target, "target");
        this.workingFolder = workingFolder;
        this.source = source;
        this.target = target;
    }

    @Override
    public ToolRunner.ArgumentBuilder getArgumentBuilder() {
        return super.getArgumentBuilder()
                .setWorkingDirectory(workingFolder)
                .add(target);
    }

    /**
     * Example output, where the requested item is marked and the tabs (\t) denote the relationship:
     * <pre>
     * $/project/main/file.txt
     * >> \t$/project/dev/file.txt\tBranched from version 120 <<
     * \t\t$/project/feature/file.txt\tBranched from version 130
     * </pre>
     */
    @Override
    public Pair<String, Integer> parseOutput(final String stdout, final String stderr) {
        throwIfError(stderr);

        // Paths of the items from the root of the tree to the current line
        final List<String> path = new ArrayList<>();
        for (final String line : getLines(stdout)) {
            final Matcher branch = BRANCH_PATTERN.matcher(line);
            if (!branch.matches()) {
                continue;
            }

            final int level = Math.min(branch.group(1).length(), path.size());
            path.subList(level, path.size()).clear();
            path.add(branch.group(2));

            if (level > 0 && branch.group(3) != null && areRelated(path.get(level - 1), path.get(level))) {
                return Pair.create(path.get(level - 1), Integer.parseInt(branch.group(3)));
            }
        }

        return null;
    }

    private boolean areRelated(final String parent, final String child) {
        return StringUtils.equalsIgnoreCase(parent, source) && StringUtils.equalsIgnoreCase(child, target)
                || StringUtils.equalsIgnoreCase(parent, target) && StringUtils.equalsIgnoreCase(child, source);
    }
}
