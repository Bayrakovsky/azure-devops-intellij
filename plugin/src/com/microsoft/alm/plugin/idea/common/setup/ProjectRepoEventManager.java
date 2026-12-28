// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.setup;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectCloseListener;
import com.intellij.openapi.startup.StartupActivity;
import com.microsoft.alm.common.utils.ArgumentHelper;
import com.microsoft.alm.plugin.context.RepositoryContextManager;
import com.microsoft.alm.plugin.events.ServerEventManager;
import com.microsoft.alm.plugin.idea.common.ui.star.StarRequest;
import com.microsoft.alm.plugin.idea.common.utils.EventContextHelper;
import git4idea.repo.GitRepository;
import git4idea.repo.GitRepositoryChangeListener;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * The purpose of this class is to listen for IDEA events like project changed or repository changed and
 * notify the ServerEventManager to fire all changed events.
 * <p>
 * The project opened event is delivered via {@link ProjectOpenedActivity} (registered as a
 * {@code postStartupActivity} in plugin.xml), the project closing event via {@link ProjectCloseEventListener}
 * (registered as a {@code projectListeners} entry on the {@link ProjectCloseListener} topic).
 */
public class ProjectRepoEventManager {
    private static final Logger logger = LoggerFactory.getLogger(ProjectRepoEventManager.class);

    private static boolean repositoryChanging = false;

    private static class Holder {
        private static final ProjectRepoEventManager INSTANCE = new ProjectRepoEventManager();
    }

    public static ProjectRepoEventManager getInstance() {
        return Holder.INSTANCE;
    }

    protected ProjectRepoEventManager() {
        logger.info("ProjectRepoEventManager created");
    }

    private void triggerServerEvents(final String sender, final Project project, final GitRepository repository) {
        ArgumentHelper.checkNotEmptyString(sender, "sender");
        ArgumentHelper.checkNotNull(project, "project");

        final Map<String, Object> context = EventContextHelper.createContext(sender);
        EventContextHelper.setProject(context, project);
        if (repository != null) {
            EventContextHelper.setRepository(context, repository);
        }

        // Fire all events
        ServerEventManager.getInstance().triggerAllEvents(context);
    }

    private static void subscribeToRepoChangeEvents(@NotNull final Project project) {
        project.getMessageBus().connect().subscribe(GitRepository.GIT_REPO_CHANGE, new GitRepositoryChangeListener() {
            @Override
            public void repositoryChanged(@NotNull final GitRepository repository) {
                if (repositoryChanging) {
                    // We are already in the middle of a change, so ignore the event
                    // There is a case where we get into an infinite loop here if we don't ignore the message
                    logger.info("Ignoring repository changed event since we are already in the middle of a change.");
                } else {
                    try {
                        repositoryChanging = true;
                        logger.info("repository changed");
                        ProjectRepoEventManager.getInstance().triggerServerEvents(EventContextHelper.SENDER_REPO_CHANGED, project, repository);
                    } finally {
                        repositoryChanging = false;
                    }
                }
            }
        });
    }

    public static class ProjectOpenedActivity implements StartupActivity.DumbAware {
        @Override
        public void runActivity(@NotNull final Project project) {
            ProjectRepoEventManager.getInstance().triggerServerEvents(EventContextHelper.SENDER_PROJECT_OPENED, project, null);
            subscribeToRepoChangeEvents(project);
            StarRequest.projectOpened(project);
        }
    }

    public static class ProjectCloseEventListener implements ProjectCloseListener {
        @Override
        public void projectClosing(@NotNull final Project project) {
            ProjectRepoEventManager.getInstance().triggerServerEvents(EventContextHelper.SENDER_PROJECT_CLOSING, project, null);
            // The workspace may be different when the project is opened again
            RepositoryContextManager.getInstance().remove(project.getBasePath());
        }
    }
}
