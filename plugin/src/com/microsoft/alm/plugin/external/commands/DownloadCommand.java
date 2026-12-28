// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.ToolRunner;
import com.microsoft.alm.plugin.external.exceptions.ToolParseFailureException;
import org.apache.commons.lang.ArrayUtils;
import org.apache.commons.lang.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * This command calls View to get the contents of the file at the version provided and write them to the destination
 * file.
 * <p/>
 * This command actually wraps the print command:
 * print [/version:<value>] <itemSpec>
 */
public class DownloadCommand extends Command<String> {
    private static final String FILE_NOT_FOUND_ERROR = "The specified file does not exist at the specified version";
    /** Old versions of TF print "WARN -- Unable to construct Telemetry Client" before the content of a file. */
    private static final byte[] WARNING_PREFIX = "WARN -- ".getBytes(StandardCharsets.US_ASCII);

    private final String localPath;
    private final int version;
    private final String destination;
    private final boolean ignoreFileNotFound;
    private final ByteArrayOutputStream content = new ByteArrayOutputStream();
    private boolean isFileNotFound;

    public DownloadCommand(final ServerContext context, final String localPath, final int version, final String destination, final boolean ignoreFileNotFound) {
        super("print", context, true, false);
        ArgumentHelper.checkNotEmptyString(localPath, "localPath");
        ArgumentHelper.checkNotEmptyString(destination, "destination");
        this.localPath = localPath;
        this.version = version;
        this.destination = destination;
        this.ignoreFileNotFound = ignoreFileNotFound;
    }

    /**
     * Only one thread loads the content of a file, and the others wait for it (see {@code TFSContentStoreFactory}).
     */
    @Override
    protected boolean isWaitingForUserAllowed() {
        return false;
    }

    @Override
    public ToolRunner.ArgumentBuilder getArgumentBuilder() {
        final ToolRunner.ArgumentBuilder builder = super.getArgumentBuilder()
                .add(localPath);
        if (version > 0) {
            builder.addSwitch("version", Integer.toString(version));
        }
        return builder;
    }

    /**
     * The file may have any encoding and line endings, or no text at all, so only its bytes are used.
     */
    @Override
    protected void processStandardOutput(final byte[] buffer, final int offset, final int length) {
        content.write(buffer, offset, length);
    }

    /**
     * Returns the destination of the file or throws an error if one occurred
     */
    @Override
    public String parseOutput(final String stdout, final String stderr) {
        // Check for "The specified file does not exist at the specified version" and write out an empty file
        isFileNotFound = ignoreFileNotFound && StringUtils.containsIgnoreCase(stderr, FILE_NOT_FOUND_ERROR);
        if (!isFileNotFound) {
            super.throwIfError(stderr);
        }

        try {
            Files.write(Paths.get(destination), isFileNotFound ? new byte[0] : withoutWarnings(content.toByteArray()));
        } catch (IOException e) {
            // throw any errors that occur
            throw new ToolParseFailureException(e);
        }

        // Return the path to the file
        return destination;
    }

    @Override
    public int interpretReturnCode(final int returnCode) {
        return isFileNotFound ? 0 : returnCode;
    }

    private static byte[] withoutWarnings(final byte[] output) {
        int start = 0;
        while (output.length - start >= WARNING_PREFIX.length
                && Arrays.equals(output, start, start + WARNING_PREFIX.length, WARNING_PREFIX, 0, WARNING_PREFIX.length)) {
            final int lineEnd = ArrayUtils.indexOf(output, (byte) '\n', start);
            start = lineEnd < 0 ? output.length : lineEnd + 1;
        }
        return Arrays.copyOfRange(output, start, output.length);
    }
}
