// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.ui.star;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.project.Project;
import com.microsoft.alm.plugin.services.PropertyService;
import org.jetbrains.annotations.NotNull;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Asks the user, once, to star the project on GitHub. The request comes after the first operation the plugin completed
 * for the user, so they already know what they are asked about, and it never interrupts anything: see
 * {@link StarRequestDialog}.
 */
public final class StarRequest {
    private static final AtomicBoolean showWhenProjectOpens = new AtomicBoolean();

    private StarRequest() {
    }

    /**
     * To be called when an operation the user started has succeeded. Safe to call from any thread and any number of
     * times: the window is shown only when {@link StarRequestPolicy} allows it.
     */
    public static void operationSucceeded(@NotNull final Project project) {
        final Application application = ApplicationManager.getApplication();
        if (application == null || application.isUnitTestMode() || application.isHeadlessEnvironment()) {
            return;
        }

        // The non-modal state postpones the window until no other dialog or modal progress is open.
        application.invokeLater(() -> showIfAllowed(project), ModalityState.nonModal(), project.getDisposed());
    }

    /**
     * To be called instead of {@link #operationSucceeded} when the operation is about to open another project (checkout):
     * the window is shown in that project rather than while the IDE is switching to it.
     */
    public static void showWhenProjectOpens() {
        showWhenProjectOpens.set(true);
    }

    public static void projectOpened(@NotNull final Project project) {
        if (showWhenProjectOpens.getAndSet(false)) {
            operationSucceeded(project);
        }
    }

    private static void showIfAllowed(@NotNull final Project project) {
        final PropertyService propertyService = PropertyService.getInstance();
        final String storedValue = propertyService.getProperty(PropertyService.PROP_STAR_REQUEST);
        if (!StarRequestPolicy.shouldShow(storedValue, LocalDate.now())) {
            return;
        }

        // Stored before the window is shown and saved to disk right away: if the project is closed or the IDE is killed
        // while the window is open, the user is not asked again. Clearing the checkbox overwrites this value.
        propertyService.setProperty(PropertyService.PROP_STAR_REQUEST, StarRequestPolicy.NEVER);
        final Application application = ApplicationManager.getApplication();
        application.executeOnPooledThread(application::saveSettings);
        new StarRequestDialog(project).show();
    }

    /**
     * Forgets the stored answer and goes through the same path as a successful operation.
     */
    public static class ShowStarRequestAction extends AnAction {
        public ShowStarRequestAction() {
            super("[Internal] Show Star Request");
        }

        @Override
        public void actionPerformed(@NotNull final AnActionEvent e) {
            final Project project = e.getProject();
            if (project != null) {
                PropertyService.getInstance().setProperty(PropertyService.PROP_STAR_REQUEST, null);
                operationSucceeded(project);
            }
        }
    }
}
