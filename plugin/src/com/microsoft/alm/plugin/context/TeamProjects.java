// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.context;

import com.microsoft.alm.common.ProjectState;
import com.microsoft.alm.core.webapi.CoreHttpClient;
import com.microsoft.alm.core.webapi.model.TeamProjectReference;

import java.util.ArrayList;
import java.util.List;

public final class TeamProjects {
    private static final int PAGE_SIZE = 100;

    private TeamProjects() {
    }

    /**
     * The server returns only the first 100 projects unless asked for more, so this method goes through all the pages.
     * The client library doesn't accept a missing state filter here; WELL_FORMED is what the server uses without one.
     */
    public static List<TeamProjectReference> getAll(final CoreHttpClient client) {
        final List<TeamProjectReference> projects = new ArrayList<>();
        List<TeamProjectReference> page;
        do {
            page = client.getProjects(ProjectState.WELL_FORMED, PAGE_SIZE, projects.size());
            if (page != null) {
                projects.addAll(page);
            }
        } while (page != null && page.size() == PAGE_SIZE);
        return projects;
    }
}
