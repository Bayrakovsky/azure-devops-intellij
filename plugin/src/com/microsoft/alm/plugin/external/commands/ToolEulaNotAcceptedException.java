// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.commands;

import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.tfvc.ui.settings.LicenseKind;
import org.jetbrains.annotations.NotNull;

public class ToolEulaNotAcceptedException extends RuntimeException {

    private final @NotNull LicenseKind myLicenseKind;
    public @NotNull LicenseKind getLicenseKind() {
        return myLicenseKind;
    }

    public ToolEulaNotAcceptedException(@NotNull LicenseKind licenseKind) {
        super(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_EULA_ACCEPTANCE_IS_REQUIRED));
        myLicenseKind = licenseKind;
    }
}
