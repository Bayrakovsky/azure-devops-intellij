// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.ui.settings;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManager;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.vcs.changes.VcsDirtyScopeManager;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.JBUI;
import com.microsoft.alm.helpers.Path;
import com.microsoft.alm.plugin.external.commands.ToolEulaNotAcceptedException;
import com.microsoft.alm.plugin.external.reactive.ReactiveTfvcClientHolder;
import com.microsoft.alm.plugin.external.tools.TfTool;
import com.microsoft.alm.plugin.external.utils.ProcessHelper;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.tfvc.core.TFVCNotifications;
import com.microsoft.alm.plugin.services.PropertyService;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;
import org.slf4j.LoggerFactory;

import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.function.Supplier;
import java.util.jar.JarFile;

public class EULADialog extends DialogWrapper {
    private final static org.slf4j.Logger logger = LoggerFactory.getLogger(EULADialog.class);
    private static final LicenseRequests ourRequests = new LicenseRequests(
            action -> ApplicationManager.getApplication().invokeLater(
                    action,
                    ModalityState.any()), // it should be shown even if there's a modal dialog (e.g. a commit one)
            EULADialog::isWaitingAllowed,
            EULADialog::askUser);
    private final JBScrollPane myScrollPane;
    private final Boolean myEulaTextFound;

    private interface OnEulaAccepted {
        void run() throws Exception;
    }

    private final OnEulaAccepted onAccept;

    private EULADialog(@Nullable Project project, @NotNull String title, @Nullable String eulaText, boolean isPlainText, OnEulaAccepted onAccept) {
        super(project);
        this.onAccept = onAccept;
        myEulaTextFound = eulaText != null;

        JComponent component;
        if (isPlainText) {
            JTextArea textArea = new JTextArea();
            textArea.setText(eulaText);
            textArea.setLineWrap(true);
            textArea.setWrapStyleWord(true);
            textArea.setMinimumSize(null);
            textArea.setEditable(false);
            textArea.setCaretPosition(0);
            textArea.setBackground(null);
            textArea.setBorder(JBUI.Borders.empty());

            component = textArea;
        } else {
            JEditorPane editor = new JEditorPane();
            editor.setContentType("text/html");
            editor.getDocument().putProperty("IgnoreCharsetDirective", Boolean.TRUE); // work around <meta> tag
            editor.setText(eulaText);
            editor.setEditable(false);
            editor.setCaretPosition(0);
            editor.setMinimumSize(null);
            editor.setBorder(JBUI.Borders.empty());

            component = editor;
        }

        myScrollPane = new JBScrollPane(component);
        myScrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        myScrollPane.setPreferredSize(JBUI.size(800, 600)); // otherwise it's the size of the whole text

        setModal(true);
        setTitle(title);

        setOKButtonText("Accept");
        getOKAction().putValue(DEFAULT_ACTION, null);

        setCancelButtonText("Decline");
        getCancelAction().putValue(DEFAULT_ACTION, Boolean.TRUE);

        init();
    }

    private static EULADialog forCommandLineClient(@Nullable Project project) {
        return new EULADialog(
                project,
                "Team Foundation Command-Line Client EULA",
                getCommandLineClientEulaText(),
                true,
                EULADialog::acceptClientEula);
    }

    private static EULADialog forTfsSdk(@Nullable Project project) {
        return new EULADialog(
                project,
                "Team Foundation SDK for Java License Terms",
                getTfsSdkEulaText(),
                false,
                EULADialog::acceptSdkEula);
    }

    @Nullable
    private static String getCommandLineClientEulaText() {
        String tfLocation = TfTool.getLocation();
        if (tfLocation == null) {
            return null;
        }

        try {
            // The client may be started through a link
            java.nio.file.Path clientPath = Paths.get(tfLocation).toRealPath();
            java.nio.file.Path jarPath = clientPath.resolveSibling("lib").resolve("com.microsoft.tfs.client.common.jar");
            try (JarFile jarFile = new JarFile(jarPath.toFile());
                 InputStream eulaStream = jarFile.getInputStream(jarFile.getEntry("eula.txt"))) {
                return new String(eulaStream.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException | InvalidPathException e) {
            // e.g. it's a script which starts the client from another folder
            logger.warn("Cannot read EULA text of the client " + tfLocation, e);
            return null;
        }
    }

    @Nullable
    private static String getTfsSdkEulaText() {
        java.nio.file.Path licensePath = ReactiveTfvcClientHolder.getClientBackendPath().resolve("license.html");
        try {
            return new String(Files.readAllBytes(licensePath), StandardCharsets.UTF_8);
        } catch (IOException e) {
            logger.error("Can't read EULA text from " + licensePath, e);
            return null;
        }
    }

    @TestOnly
    public static void acceptClientEula() throws IOException, InterruptedException {
        String tfLocation = TfTool.getLocation();
        Process process = ProcessHelper.startProcess(
                Path.getDirectoryName(tfLocation), Arrays.asList(tfLocation, "eula", SystemInfo.isWindows ? "/accept" : "-accept"));
        int exitCode = process.waitFor();
        if (exitCode != 0 && exitCode != 1) { // 1: it was accepted before
            throw new IOException("The client hasn't accepted the EULA, its exit code is " + exitCode);
        }
    }

    @TestOnly
    public static void acceptSdkEula() {
        PropertyService propertyService = PropertyService.getInstance();
        propertyService.setProperty(PropertyService.PROP_TF_SDK_EULA_ACCEPTED, "true");
    }

    @Override
    public void doOKAction() {
        try {
            onAccept.run();
            close(OK_EXIT_CODE);
            refreshStatuses();
        } catch (Exception e) {
            logger.error("Can't accept EULA", e);
            doCancelAction();
        }
    }

    @Nullable
    @Override
    protected JComponent createCenterPanel() {
        return myScrollPane;
    }

    /**
     * Executes the activity and shows the license agreement if it's necessary.
     *
     * @param activity activity to execute on the current thread. May be executed twice if it throws a
     *                 {@link ToolEulaNotAcceptedException}.
     * @throws ToolEulaNotAcceptedException will be thrown if the user has declined the license agreement.
     * @return either the activity result or null if the license isn't accepted yet, and the current thread may not wait
     * for the user.
     */
    public static <T> @Nullable T executeWithGuard(@Nullable Project project, @NotNull Supplier<T> activity) {
        return ourRequests.execute(project, activity);
    }

    /**
     * Shows the license agreement if it wasn't shown in the current session, and doesn't wait for the answer.
     */
    public static void requestAcceptance(@NotNull LicenseKind licenseKind, @Nullable Project project) {
        ourRequests.request(licenseKind, project);
    }

    /**
     * Shows the license agreement if it wasn't shown in the current session, and waits for the answer if the current
     * thread may do it.
     *
     * @return true if the license is accepted, so it makes sense to repeat the operation.
     */
    public static boolean askToAccept(@NotNull LicenseKind licenseKind) {
        return ourRequests.ask(licenseKind, null);
    }

    /**
     * Waiting for the UI thread from under a lock deadlocks the IDE.
     */
    private static boolean isWaitingAllowed() {
        var application = ApplicationManager.getApplication();
        return application != null
                && !application.isDispatchThread()
                && !application.isReadAccessAllowed()
                && !application.isWriteAccessAllowed();
    }

    private static boolean askUser(@NotNull LicenseKind licenseKind, @Nullable Project project) {
        if (ApplicationManager.getApplication().isHeadlessEnvironment()) {
            return false;
        }

        if (showLicense(licenseKind, project)) {
            return true;
        }

        // The license isn't shown again in this session, so leave a way to return to it
        TFVCNotifications.notify(
                licenseKind == LicenseKind.TfsSdk
                        ? TFVCNotifications.createSdkEulaNotification()
                        : TFVCNotifications.createCommandLineClientEulaNotification(),
                project,
                licenseKind);
        return false;
    }

    private static boolean showLicense(@NotNull LicenseKind licenseKind, @Nullable Project project) {
        EULADialog dialog = licenseKind == LicenseKind.TfsSdk ? forTfsSdk(project) : forCommandLineClient(project);
        if (dialog.myEulaTextFound) {
            return dialog.showAndGet();
        }

        String title = dialog.getTitle();
        Disposer.dispose(dialog.getDisposable());
        if (licenseKind == LicenseKind.CommandLineClient) {
            Messages.showInfoMessage(project, TfPluginBundle.message(TfPluginBundle.KEY_TFVC_EULA_NOT_FOUND), title);
        }
        return false;
    }

    /**
     * The operations which were refused have left errors, e.g. in the list of local changes.
     */
    private static void refreshStatuses() {
        for (Project project : ProjectManager.getInstance().getOpenProjects()) {
            VcsDirtyScopeManager.getInstance(project).markEverythingDirty();
        }
    }

    public static class ShowTfvcSdkEulaAction extends AnAction implements DumbAware {
        public ShowTfvcSdkEulaAction() {
            super(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_EULA_SHOW_SDK));
        }

        @Override
        public void actionPerformed(@NotNull AnActionEvent e) {
            showLicense(LicenseKind.TfsSdk, e.getProject());
        }
    }

    public static class ShowTfvcCommandLineClientEulaAction extends AnAction implements DumbAware {
        public ShowTfvcCommandLineClientEulaAction() {
            super(TfPluginBundle.message(TfPluginBundle.KEY_TFVC_EULA_SHOW_COMMAND_LINE));
        }

        @Override
        public void actionPerformed(@NotNull AnActionEvent e) {
            showLicense(LicenseKind.CommandLineClient, e.getProject());
        }
    }
}
