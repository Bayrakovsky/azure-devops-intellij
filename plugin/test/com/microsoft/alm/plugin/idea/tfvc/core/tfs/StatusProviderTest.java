// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core.tfs;

import com.intellij.openapi.vcs.FilePath;
import com.microsoft.alm.plugin.external.models.PendingChange;
import com.microsoft.alm.plugin.idea.tfvc.exceptions.TfsException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@RunWith(MockitoJUnitRunner.class)
public class StatusProviderTest {

    @Mock
    private StatusVisitor myStatusVisitor;

    @Mock
    private FilePath myFilePath;

    @Mock
    private MockedStatic<VersionControlPath> myVersionControlPath;

    @Test
    public void itemExistenceShouldBeProperlyCalculated() throws TfsException {
        PendingChange candidateChange = new PendingChange(
                "serverItem",
                "localItem.nonexistent-file",
                "version",
                "owner",
                "date",
                "lock",
                "changeType",
                "workspace",
                "computer",
                true,
                "sourceItem");

        myVersionControlPath.when(() -> VersionControlPath.getFilePath(any(String.class), any(Boolean.class)))
                .thenReturn(myFilePath);
        StatusProvider.visitByStatus(myStatusVisitor, candidateChange);

        verify(myStatusVisitor).unversioned(myFilePath, false, ServerStatus.Unversioned.INSTANCE);
    }

    @Test
    public void changeOfTheEncodingIsAModification() throws TfsException {
        visit("encoding");

        verify(myStatusVisitor).checkedOutForEdit(eq(myFilePath), eq(false), any());
    }

    @Test
    public void changeOfTheEncodingOfALockedFileIsAModification() throws TfsException {
        visit("lock, encoding");

        verify(myStatusVisitor).checkedOutForEdit(eq(myFilePath), eq(false), any());
    }

    @Test
    public void lockedFileIsNotModified() throws TfsException {
        visit("lock");

        verify(myStatusVisitor).locked(eq(myFilePath), eq(false), any());
    }

    @Test
    public void addedFileWithEncoding() throws TfsException {
        visit("add, edit, encoding");

        verify(myStatusVisitor).scheduledForAddition(eq(myFilePath), eq(false), any());
    }

    /**
     * The result of a merge if the file was renamed both in the source and in the target. Such a change must not be shown as
     * a missing file, because then it's not checked in with the others.
     */
    @Test
    public void branchedAndDeletedFileIsADeletion() throws TfsException {
        visit("merge, delete, branch");

        verify(myStatusVisitor).scheduledForDeletion(eq(myFilePath), eq(false), any());
    }

    @Test
    public void branchedFileIsAnAddition() throws TfsException {
        visit("merge, branch");

        verify(myStatusVisitor).scheduledForAddition(eq(myFilePath), eq(false), any());
    }

    private void visit(final String changeType) throws TfsException {
        myVersionControlPath.when(() -> VersionControlPath.getFilePath(any(String.class), any(Boolean.class)))
                .thenReturn(myFilePath);
        StatusProvider.visitByStatus(myStatusVisitor, new PendingChange("$/project/file", "file.nonexistent", "1", "owner",
                "date", "none", changeType, "workspace", "computer", false, ""));
    }
}
