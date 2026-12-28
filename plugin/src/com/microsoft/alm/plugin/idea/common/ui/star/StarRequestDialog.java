// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.ui.star;

import com.intellij.CommonBundle;
import com.intellij.icons.AllIcons;
import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.util.text.HtmlChunk;
import com.intellij.ui.components.BrowserLink;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.panels.VerticalLayout;
import com.intellij.util.ui.JBFont;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.microsoft.alm.plugin.idea.common.resources.Icons;
import com.microsoft.alm.plugin.idea.common.resources.TfPluginBundle;
import com.microsoft.alm.plugin.idea.common.ui.common.FeedbackAction;
import com.microsoft.alm.plugin.services.PropertyService;
import org.jetbrains.annotations.NotNull;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.LocalDate;

/**
 * Thanks the user and offers a link to star the project on GitHub. The window is modeless and does not take the focus
 * when it appears, so the user can keep working and close it whenever they like.
 */
class StarRequestDialog extends DialogWrapper {
    private static final int MESSAGE_WIDTH = 380;

    StarRequestDialog(@NotNull final Project project) {
        super(project, false, IdeModalityType.MODELESS);

        setTitle(TfPluginBundle.message(TfPluginBundle.KEY_STAR_REQUEST_TITLE));
        setOKButtonText(TfPluginBundle.message(TfPluginBundle.KEY_STAR_REQUEST_STAR));
        setOKButtonIcon(AllIcons.Nodes.Favorite);
        setCancelButtonText(CommonBundle.getCloseButtonText());
        setDoNotAskOption(new DontShowAgainOption());
        setResizable(false);
        init();
        getWindow().setAutoRequestFocus(false);
    }

    @NotNull
    @Override
    protected JComponent createCenterPanel() {
        final JBLabel header = new JBLabel(TfPluginBundle.message(TfPluginBundle.KEY_STAR_REQUEST_HEADER));
        header.setFont(JBFont.h3().asBold());

        final JBLabel message = new JBLabel(HtmlChunk.html().child(
                HtmlChunk.div("width: " + JBUI.scale(MESSAGE_WIDTH) + "px")
                        .addText(TfPluginBundle.message(TfPluginBundle.KEY_STAR_REQUEST_MESSAGE))).toString());

        final JPanel discussions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        final JBLabel question = new JBLabel(TfPluginBundle.message(TfPluginBundle.KEY_STAR_REQUEST_DISCUSSIONS_QUESTION));
        question.setBorder(JBUI.Borders.emptyRight(4));
        discussions.add(question);
        discussions.add(new BrowserLink(
                TfPluginBundle.message(TfPluginBundle.KEY_STAR_REQUEST_DISCUSSIONS_LINK),
                FeedbackAction.URL_GITHUB_DISCUSSIONS));

        final JBLabel signature = new JBLabel(TfPluginBundle.message(TfPluginBundle.KEY_STAR_REQUEST_SIGNATURE));
        signature.setForeground(UIUtil.getContextHelpForeground());

        final JPanel text = new JPanel(new VerticalLayout(8));
        text.add(header);
        text.add(message);
        text.add(discussions);
        text.add(signature);

        final JBLabel logo = new JBLabel(Icons.PLUGIN_LOGO);
        logo.setVerticalAlignment(SwingConstants.TOP);

        final JPanel panel = new JPanel(new BorderLayout(JBUI.scale(16), 0));
        panel.setBorder(JBUI.Borders.emptyBottom(8));
        panel.add(logo, BorderLayout.WEST);
        panel.add(text, BorderLayout.CENTER);
        return panel;
    }

    @Override
    protected void doOKAction() {
        BrowserUtil.browse(FeedbackAction.URL_GITHUB_REPOSITORY);
        super.doOKAction();
    }

    /**
     * The checkbox is selected from the start: closing the window without touching anything means it never comes back.
     * <p>
     * The base class is fully qualified because in a {@link DialogWrapper} the simple name refers to the nested
     * interface that is deprecated for removal.
     */
    private static class DontShowAgainOption extends com.intellij.openapi.ui.DoNotAskOption.Adapter {
        @Override
        public boolean isSelectedByDefault() {
            return true;
        }

        @Override
        public boolean shouldSaveOptionsOnCancel() {
            return true;
        }

        @NotNull
        @Override
        public String getDoNotShowMessage() {
            return TfPluginBundle.message(TfPluginBundle.KEY_STAR_REQUEST_DONT_SHOW_AGAIN);
        }

        @Override
        public void rememberChoice(final boolean isSelected, final int exitCode) {
            PropertyService.getInstance().setProperty(
                    PropertyService.PROP_STAR_REQUEST,
                    StarRequestPolicy.valueAfterClose(exitCode == OK_EXIT_CODE, !isSelected, LocalDate.now()));
        }
    }
}
