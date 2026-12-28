// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core.revision;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vcs.LocalFilePath;
import com.intellij.openapi.vcs.VcsException;
import com.intellij.openapi.vcs.changes.ByteBackedContentRevision;
import com.microsoft.alm.plugin.external.commands.FakeTf;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.core.TFSVcs;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

@RunWith(MockitoJUnitRunner.class)
public class TFSContentRevisionTest extends IdeaAbstractTest {
    private static final String DATE = "2026-12-27T10:00:00.000+0300";

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Mock
    private Project project;
    @Mock
    private TFSVcs vcs;
    @Mock
    private MockedStatic<TFSVcs> tfsVcsStatic;

    @Before
    public void setUp() {
        tfsVcsStatic.when(() -> TFSVcs.getInstance(project)).thenReturn(vcs);
        tfsVcsStatic.when(() -> TFSVcs.convertToVcsException(Mockito.any())).thenCallRealMethod();
    }

    /** The IDE doesn't show the mark in the local file, so the first line would be always different. */
    @Test
    public void byteOrderMarkIsNotPartOfText() throws Exception {
        try (FakeTf ignored = tf("printf '\\357\\273\\277text\\r\\n'")) {
            assertEquals("text\r\n", createRevision("file.cs", 12).getContent());
        }
        try (FakeTf ignored = tf("printf '\\377\\376a\\000'")) {
            assertEquals("a", createRevision("file.txt", 12).getContent());
        }
    }

    /** The IDE needs the bytes to compare images and other binary files. */
    @Test
    public void byteOrderMarkTellsCharset() {
        for (String name : new String[]{"UTF-8", "UTF-16LE", "UTF-16BE", "UTF-32LE", "UTF-32BE"}) {
            Charset charset = Charset.forName(name);
            assertEquals(name, "текст\n", TFSContentRevision.decode("\uFEFFтекст\n".getBytes(charset), StandardCharsets.US_ASCII));
            assertEquals(name, "текст\n", TFSContentRevision.decode("текст\n".getBytes(charset), charset));
            assertEquals(name, "", TFSContentRevision.decode("\uFEFF".getBytes(charset), StandardCharsets.US_ASCII));
        }
        assertEquals("", TFSContentRevision.decode(new byte[0], StandardCharsets.UTF_8));
    }

    @Test
    public void bytesAreAvailable() throws Exception {
        try (FakeTf ignored = tf("printf '\\211PNG\\r\\n\\032\\n\\000'")) {
            byte[] content = ((ByteBackedContentRevision) createRevision("image.png", 12)).getContentAsBytes();

            assertArrayEquals(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0}, content);
        }
    }

    @Test
    public void contentIsDownloadedOnce() throws Exception {
        try (FakeTf tf = tf("echo run >> runs.txt\nprintf text")) {
            assertEquals("text", createRevision("once.txt", 12).getContent());
            assertEquals("text", createRevision("once.txt", 12).getContent());

            assertEquals("run\n", tf.read("runs.txt"));
        }
    }

    /** E.g. the same changeset has changed both the source and the target of a merge. */
    @Test
    public void versionsOfDifferentServerItemsAreNotMixedUp() throws Exception {
        LocalFilePath path = new LocalFilePath(new File(temporaryFolder.getRoot(), "merged.txt").getPath(), false);
        try (FakeTf ignored = tf("echo \"$line\" | sed 's/.* \\$/$/'")) {
            assertEquals("$/project/dev/merged.txt -version:12\n",
                    TFSContentRevision.createRenameRevision(project, path, 12, DATE, "$/project/dev/merged.txt").getContent());
            assertEquals("$/project/main/merged.txt -version:12\n",
                    TFSContentRevision.createRenameRevision(project, path, 12, DATE, "$/project/main/merged.txt").getContent());
        }
    }

    @Test
    public void reasonOfFailureIsShown() throws Exception {
        try (FakeTf ignored = tf("echo 'Unknown host: server' >&2\nexit 100")) {
            VcsException error = assertThrows(VcsException.class, () -> createRevision("failed.txt", 12).getContent());
            assertEquals("Unknown host: server", error.getMessage().trim());
        }
        // a failure isn't remembered
        try (FakeTf ignored = tf("printf text")) {
            assertEquals("text", createRevision("failed.txt", 12).getContent());
        }
    }

    private FakeTf tf(String script) throws IOException {
        return new FakeTf(temporaryFolder.newFolder(), script);
    }

    private TFSContentRevision createRevision(String fileName, int changeset) {
        LocalFilePath path = new LocalFilePath(new File(temporaryFolder.getRoot(), fileName).getPath(), false);
        return TFSContentRevision.create(project, path, changeset, DATE);
    }
}
