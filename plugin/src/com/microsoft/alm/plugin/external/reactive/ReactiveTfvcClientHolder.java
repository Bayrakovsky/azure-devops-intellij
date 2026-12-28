// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.reactive;

import com.intellij.execution.ExecutionException;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.SystemInfo;
import com.microsoft.alm.plugin.external.commands.ToolEulaNotAcceptedException;
import com.microsoft.alm.plugin.idea.common.settings.SettingsChangedNotifier;
import com.microsoft.alm.plugin.idea.tfvc.ui.settings.EULADialog;
import com.microsoft.alm.plugin.idea.tfvc.ui.settings.LicenseKind;
import com.microsoft.alm.plugin.services.PropertyService;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

public class ReactiveTfvcClientHolder implements Disposable {

    public static ReactiveTfvcClientHolder getInstance() {
        return ApplicationManager.getApplication().getService(ReactiveTfvcClientHolder.class);
    }

    public static Path getClientBackendPath() {
        // Locate the plugin installation directory without the internal PluginManager API: the plugin's
        // class jars live under <pluginRoot>/lib, so the bundled backend sits two directories up.
        Path clientJar = Objects.requireNonNull(PathManager.getJarForClass(ReactiveTfvcClientHolder.class));
        return clientJar.getParent().getParent().resolve("backend");
    }

    private final Object myClientLock = new Object();
    private CompletableFuture<ReactiveTfvcClientHost> myClient;

    public ReactiveTfvcClientHolder() {
        ApplicationManager.getApplication().getMessageBus()
                .connect(this)
                .subscribe(SettingsChangedNotifier.SETTINGS_CHANGED_TOPIC, propertyKey -> {
                    if (propertyKey.equals(PropertyService.PROP_TFVC_USE_REACTIVE_CLIENT)
                        || propertyKey.equals(PropertyService.PROP_REACTIVE_CLIENT_MEMORY)) {
                        destroyClientIfExists();
                    }
                });
    }

    public CompletionStage<ReactiveTfvcClientHost> getClient(@Nullable Project project) {
        ensureEulaAccepted(project);

        synchronized (myClientLock) {
            if (myClient == null || hasFailed(myClient)) {
                try {
                    return myClient = createNewClientAsync();
                } catch (Throwable t) {
                    CompletableFuture<ReactiveTfvcClientHost> result = new CompletableFuture<>();
                    result.completeExceptionally(t);
                    return result;
                }
            }

            return myClient;
        }
    }

    /**
     * The client process may fail to start, and it may also crash or be killed later.
     */
    private static boolean hasFailed(@NotNull CompletableFuture<ReactiveTfvcClientHost> client) {
        return client.isCompletedExceptionally() || client.isDone() && !client.join().isAlive();
    }

    @Override
    public void dispose() {
        destroyClientIfExists();
    }

    private void ensureEulaAccepted(@Nullable Project project) {
        PropertyService propertyService = PropertyService.getInstance();
        String eulaAccepted = propertyService.getProperty(PropertyService.PROP_TF_SDK_EULA_ACCEPTED);
        if (!"true".equalsIgnoreCase(eulaAccepted)) {
            // Never wait here: getClient is often called from a background thread holding a read lock, and waiting for the
            // EDT from under it deadlocks the IDE. Show the dialog asynchronously and fail this request; after the user
            // accepts the EULA, the next client request will succeed.
            EULADialog.requestAcceptance(LicenseKind.TfsSdk, project);
            throw new ToolEulaNotAcceptedException(LicenseKind.TfsSdk);
        }
    }

    private void destroyClientIfExists() {
        synchronized (myClientLock) {
            if (myClient == null)
                return;

            myClient.thenAccept(ReactiveTfvcClientHost::terminate);
            myClient = null;
        }
    }

    private CompletableFuture<ReactiveTfvcClientHost> createNewClientAsync() throws ExecutionException {
        Path clientPath = getClientBackendPath()
                .resolve("bin")
                .resolve(SystemInfo.isWindows ? "backend.bat" : "backend");
        ReactiveTfvcClientHost client = ReactiveTfvcClientHost.create(this, clientPath);
        return client.startAsync().thenApply(unused -> client).toCompletableFuture();
    }
}
