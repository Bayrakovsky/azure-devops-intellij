// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.extensions;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.vcs.VcsKey;
import com.intellij.openapi.vcs.VcsRootChecker;
import com.microsoft.alm.plugin.external.commands.ToolEulaNotAcceptedException;
import com.microsoft.alm.plugin.external.exceptions.ToolAuthenticationException;
import com.microsoft.alm.plugin.external.tools.TfTool;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import com.microsoft.alm.plugin.idea.tfvc.core.TfvcWorkspaceLocator;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TFVCUtil;
import com.microsoft.alm.plugin.idea.tfvc.ui.settings.EULADialog;
import com.intellij.openapi.vfs.VirtualFile;
import com.microsoft.tfs.model.connector.TfsDetailedWorkspaceInfo;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.nio.file.Paths;

public class TfvcRootChecker extends VcsRootChecker {
    private static final Logger ourLogger = Logger.getInstance(TfvcRootChecker.class);

    private final TfvcRootCache myCache = new TfvcRootCache();

    /**
     * Checks if registered mapping can be used to perform VCS operations. According to the specification, returns
     * {@code true} if unsure.
     * <p>
     * Must never call the TFVC client: this runs on project open before the reactive backend is warm, and any
     * blocking call here freezes the IDE. The cache-aware logic answers from {@link TfvcRootCache} only; an
     * {@code UNKNOWN} status yields {@code true}, and {@link #isRoot(VirtualFile)} resolves it later.
     */
    @Override
    public boolean validateRoot(@NotNull VirtualFile file) {
        return validateRoot(file.getPath());
    }

    public boolean validateRoot(@NotNull String pathString) {
        Path path = Paths.get(pathString);
        Path fileName = path.getFileName();
        if (fileName != null && (isVcsDir(fileName.toString()) || fileName.toString().startsWith("$")))
            return false;

        if (TFVCUtil.isInServiceDirectory(pathString))
            return false;

        TfvcRootCache.CachedStatus cachedStatus = myCache.get(path);
        return cachedStatus == TfvcRootCache.CachedStatus.UNKNOWN
                || cachedStatus == TfvcRootCache.CachedStatus.IS_MAPPING_ROOT; // known as not a root otherwise
    }

    /**
     * Called by the platform for every directory it scans, so it must never throw: the platform reports each thrown
     * exception as a plugin error. A TFVC client failure yields {@code false} and is only logged.
     */
    @Override
    public boolean isRoot(@NotNull VirtualFile file) {
        return isRootPath(file.getPath());
    }

    private boolean isRootPath(@NotNull String path) {
        if (!validateRoot(path))
            return false;

        if (StringUtil.isEmpty(TfTool.getLocation()))
            return false;

        TfvcRootCache.CachedStatus cachedStatus = myCache.get(Paths.get(path));
        switch (cachedStatus) {
            case IS_MAPPING_ROOT:
                return true;
            case NO_ROOT:
            case UNDER_MAPPING_ROOT:
                return false;
        }

        // Will get here only if cachedStatus == UNKNOWN.
        try {
            return isMappingRoot(path);
        } catch (ToolEulaNotAcceptedException ex) {
            // The IDE reports any exception thrown from here as an error of the plugin
            ourLogger.info("The license agreement isn't accepted, so it's unknown whether it's a TFVC workspace: " + path);
            return false;
        }
    }

    private boolean isMappingRoot(@NotNull String path) {
        return Boolean.TRUE.equals(EULADialog.executeWithGuard(null, () -> {
            TfsDetailedWorkspaceInfo workspace = null;
            Path workspacePath = Paths.get(path);
            try {
                workspace = TfvcWorkspaceLocator.getPartialWorkspace(null, workspacePath, true);
            } catch (ToolAuthenticationException ex) {
                ourLogger.warn(ex);
            } catch (ToolEulaNotAcceptedException ex) {
                throw ex; // handled by EULADialog.executeWithGuard
            } catch (RuntimeException ex) {
                // Not cached: the failure may be transient (e.g. the client isn't ready yet), so a real root must not
                // stay hidden.
                ourLogger.warn("Cannot determine TFVC workspace for path \"" + path + "\": " + ex.getMessage());
                return false;
            }

            if (workspace == null) {
                ourLogger.info("TFVC workspace could not be determined from path \"" + path + "\"");
                myCache.putNoMappingsFor(workspacePath);
                return false;
            }

            myCache.putMappings(workspace.getMappings());
            return workspace.getMappings().stream()
                    .anyMatch(mapping -> FileUtil.pathsEqual(path, mapping.getLocalPath().getPath()));
        }));
    }

    @Override
    public boolean isVcsDir(@NotNull String path) {
        return path.equalsIgnoreCase("$tf") || path.equalsIgnoreCase(".tf");
    }

    @NotNull
    @Override
    public VcsKey getSupportedVcs() {
        return TFSVcs.getKey();
    }
}
