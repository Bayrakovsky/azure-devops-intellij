// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.ui;

import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.util.ui.UIUtil;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import org.junit.Before;
import org.junit.Test;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MergeBranchFormTest extends IdeaAbstractTest {
    private static final String SOURCE = "$/Proj/main";

    private final List<String> loadedSources = new ArrayList<>();
    private List<String> branches = Arrays.asList("$/Proj/dev", "$/Proj/release");

    private MergeBranchForm form;
    private JTextField source;
    private JComboBox<?> target;

    @Before
    public void setUp() {
        createForm();
    }

    /** The first branch may be a wrong one, so the user has to choose. */
    @Test
    public void targetHasToBeChosen() {
        assertNull(form.getTargetPath());
        assertEquals("Select the branch to merge the changes into.", form.validateTarget().message);

        target.setSelectedItem("$/Proj/release");

        assertEquals("$/Proj/release", form.getTargetPath());
        assertNull(form.validateTarget());
    }

    @Test
    public void missingBranchesAreExplained() {
        branches = Collections.emptyList();
        createForm();

        assertEquals("The source has no branches to merge the changes into.", form.validateTarget().message);
    }

    @Test
    public void chosenTargetSurvivesFocusChange() {
        target.setSelectedItem("$/Proj/release");

        leaveSourceField();

        assertEquals("$/Proj/release", form.getTargetPath());
        assertEquals(Collections.singletonList(SOURCE), loadedSources);
    }

    @Test
    public void branchesOfNewSourceAreLoaded() {
        target.setSelectedItem("$/Proj/release");
        branches = Arrays.asList("$/Proj/main", "$/Proj/release");
        source.setText("$/Proj/dev");

        leaveSourceField();

        assertEquals(Arrays.asList(SOURCE, "$/Proj/dev"), loadedSources);
        assertEquals("$/Proj/main", target.getItemAt(0));
        assertNull(form.getTargetPath());
    }

    private void createForm() {
        form = new MergeBranchForm(null, null, SOURCE, true, "Merge", path -> {
            loadedSources.add(path);
            return branches;
        });
        for (final JLabel label : UIUtil.findComponentsOfType(form.getContentPanel(), JLabel.class)) {
            final Component component = label.getLabelFor();
            if (component instanceof JTextField) {
                source = (JTextField) component;
            } else if (component instanceof JComboBox) {
                target = (JComboBox<?>) component;
            }
        }
    }

    private void leaveSourceField() {
        EdtTestUtil.runInEdtAndWait(() -> {
            for (final FocusListener listener : source.getFocusListeners()) {
                if (listener.getClass().getName().startsWith(MergeBranchForm.class.getName())) {
                    listener.focusLost(new FocusEvent(source, FocusEvent.FOCUS_LOST));
                }
            }
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
        });
    }
}
