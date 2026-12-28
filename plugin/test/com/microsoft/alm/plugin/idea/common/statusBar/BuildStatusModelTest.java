// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.statusBar;

import com.intellij.openapi.project.Project;
import com.microsoft.alm.plugin.exceptions.TeamServicesException;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.services.LocalizationServiceImpl;
import com.microsoft.alm.plugin.operations.BuildStatusLookupOperation;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class BuildStatusModelTest extends IdeaAbstractTest {
    /**
     * The message of the plugin's own exceptions is only the key of the text.
     */
    @Test
    public void errorIsShownInWords() {
        final TeamServicesException error = new TeamServicesException(TeamServicesException.KEY_OPERATION_ERRORS);
        final BuildStatusLookupOperation.BuildStatusResults results = mock(BuildStatusLookupOperation.BuildStatusResults.class);
        when(results.hasError()).thenReturn(true);
        when(results.getError()).thenReturn(error);

        final String description = BuildStatusModel.create(mock(Project.class), results).getDescription();

        assertFalse(description, description.contains(TeamServicesException.KEY_OPERATION_ERRORS));
        assertEquals(TfPluginBundle.message(TfPluginBundle.KEY_STATUSBAR_BUILD_ERROR,
                LocalizationServiceImpl.getInstance().getExceptionMessage(error)), description);
    }
}
