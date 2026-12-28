// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.core.tfs.conflicts;

import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.project.Project;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ResolveConflictsController;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ResolveConflictsDialog;
import com.microsoft.alm.plugin.idea.tfvc.ui.resolve.ResolveConflictsModel;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class DialogConflictsHandlerTest extends IdeaAbstractTest {
    @Mock
    private Project project;

    @Mock
    private ResolveConflictHelper conflictHelper;

    @Mock
    private Application application;

    @Mock
    private MockedStatic<ApplicationManager> applicationManager;

    @Before
    public void setUp() {
        when(application.getDefaultModalityState()).thenReturn(ModalityState.nonModal());
        applicationManager.when(ApplicationManager::getApplication).thenReturn(application);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(application).invokeAndWait(any(), any());
    }

    @Test
    public void windowIsShownForConflicts() {
        checkWindowIsShown(true, false, true);
    }

    @Test
    public void windowIsShownIfTheConflictsCannotBeLoaded() {
        checkWindowIsShown(false, true, true);
    }

    /** tf merges changes of different lines itself, so there may be nothing left for the user. */
    @Test
    public void windowIsNotShownWithoutConflicts() {
        checkWindowIsShown(false, false, false);
    }

    private void checkWindowIsShown(final boolean hasConflicts, final boolean hasErrors, final boolean isShown) {
        try (MockedConstruction<ResolveConflictsModel> models = mockConstruction(ResolveConflictsModel.class, (model, context) -> {
                 lenient().when(model.hasConflicts()).thenReturn(hasConflicts);
                 lenient().when(model.hasErrors()).thenReturn(hasErrors);
             });
             MockedConstruction<ResolveConflictsDialog> dialogs = mockConstruction(ResolveConflictsDialog.class);
             MockedConstruction<ResolveConflictsController> controllers = mockConstruction(ResolveConflictsController.class)) {

            assertEquals(!hasConflicts && !hasErrors,
                    new DialogConflictsHandler().resolveConflicts(project, conflictHelper));

            assertEquals(1, models.constructed().size());
            final InOrder order = inOrder(models.constructed().get(0));
            order.verify(models.constructed().get(0)).loadConflicts();
            order.verify(models.constructed().get(0), atLeastOnce()).hasConflicts();

            // A window that is created but not shown would never be disposed
            assertEquals(isShown ? 1 : 0, dialogs.constructed().size());
            assertEquals(isShown ? 1 : 0, controllers.constructed().size());
            if (isShown) {
                verify(controllers.constructed().get(0)).showModalDialog();
            }
        }
    }
}
