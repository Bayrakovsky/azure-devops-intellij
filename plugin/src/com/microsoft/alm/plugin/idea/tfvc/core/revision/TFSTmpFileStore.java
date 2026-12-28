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

import com.intellij.openapi.util.io.FileUtil;
import com.microsoft.alm.plugin.idea.tfvc.core.tfs.TfsFileUtil;
import com.microsoft.alm.plugin.idea.tfvc.exceptions.TfsException;
import org.jetbrains.annotations.NonNls;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class TFSTmpFileStore implements TFSContentStore {
    @NonNls
    private static final String TMP_FILE_NAME = "idea_tfs";
    private static String myTfsTmpDir;

    private final File myTmpFile;

    TFSTmpFileStore(final String localPath, final int revision, final String actualPath) throws IOException {
        myTmpFile = new File(createTmpFileName(localPath, revision, actualPath));
        myTmpFile.deleteOnExit();
    }

    /**
     * The same local path may have another server path for the same revision, e.g. it's the source of a merge.
     */
    private static String createTmpFileName(final String localPath, final int revision, final String actualPath) throws IOException {
        final String paths = localPath + "\n" + actualPath;
        return getTfsTmpDir() + File.separator + UUID.nameUUIDFromBytes(paths.getBytes(StandardCharsets.UTF_8)) + "." + revision;
    }

    private static synchronized String getTfsTmpDir() throws IOException {
        if (myTfsTmpDir == null) {
            File tmpDir = FileUtil.createTempFile(TMP_FILE_NAME, "");
            tmpDir.delete();
            tmpDir.mkdir();
            tmpDir.deleteOnExit();
            myTfsTmpDir = tmpDir.getAbsolutePath();
        }
        return myTfsTmpDir;
    }

    public void saveContent(TfsFileUtil.ContentWriter contentWriter) throws TfsException, IOException {
        TfsFileUtil.setFileContent(myTmpFile, contentWriter);
    }

    public byte[] loadContent() throws IOException {
        InputStream fileStream = null;
        try {
            fileStream = new FileInputStream(myTmpFile);
            return fileStream.readAllBytes();
        } finally {
            if (fileStream != null) {
                fileStream.close();
            }
        }
    }

    public File getTmpFile() {
        return myTmpFile;
    }
}
