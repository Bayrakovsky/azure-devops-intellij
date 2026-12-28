// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.exceptions;

import org.apache.commons.lang.StringUtils;

/**
 * The tool could not be started, or the connection to its process was lost, so there is no exit code.
 */
public class ToolRunException extends ToolException {
    public ToolRunException(final Throwable cause) {
        super(ToolException.KEY_TF_RUN_FAILED, cause);
    }

    @Override
    public String[] getMessageParameters() {
        final String message = getCause().getLocalizedMessage();
        return new String[]{StringUtils.isEmpty(message) ? getCause().toString() : message};
    }
}
