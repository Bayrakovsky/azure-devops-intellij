// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

/*
 * Copyright 2000-2009 JetBrains s.r.o.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package com.microsoft.alm.plugin.idea.tfvc.core.revision;

import com.intellij.openapi.diagnostic.ControlFlowException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.VcsException;
import com.microsoft.alm.plugin.context.ServerContext;
import com.microsoft.alm.plugin.external.commands.DownloadCommand;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class TFSContentStoreFactory {
    private static final Logger logger = LoggerFactory.getLogger(TFSContentStoreFactory.class);

    /** Several threads of the IDE may ask for the same file at the same time, but it has to be downloaded only once. */
    private static final ConcurrentMap<File, Object> locks = new ConcurrentHashMap<>();

    /**
     * Find the store for the given file path and if it doesn't already exist create it and download the file
     *
     * @param localPath:  local path of the file
     * @param revision:   revision number of the file
     * @param actualPath: file path acknowledged by the server (could differ local path in case of renames)
     * @throws VcsException if the file can't be downloaded: it's the only exception the IDE expects from a VCS here
     */
    public static TFSContentStore findOrCreate(final String localPath, final int revision, final String actualPath, final Project project)
            throws IOException, VcsException {
        final TFSContentStore store = new TFSTmpFileStore(localPath, revision, actualPath);
        final File file = store.getTmpFile();
        synchronized (locks.computeIfAbsent(file, key -> new Object())) {
            if (!file.exists()) {
                try {
                    download(TFSVcs.getInstance(project).getServerContext(false), actualPath, revision, file);
                } catch (final RuntimeException e) {
                    if (e instanceof ControlFlowException) {
                        throw e;
                    }

                    logger.warn("Unable to download content for a TFVC file.", e);
                    throw TFSVcs.convertToVcsException(e);
                }
            }
        }
        return store;
    }

    private static void download(final ServerContext serverContext, final String path, final int revision, final File file) throws IOException {
        // The file gets its name as soon as it's complete, so the rest of a failed download can't be taken for the content
        final File temporaryFile = File.createTempFile("download", null, file.getParentFile());
        try {
            // By setting the IgnoreFileNotFound flag to true in DownloadCommand, we will get back an empty file if the file was deleted on the server or
            // for some other reason doesn't exist.
            new DownloadCommand(serverContext, path, revision, temporaryFile.getPath(), true).runSynchronously();
            Files.move(temporaryFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporaryFile.toPath());
        }
    }
}

