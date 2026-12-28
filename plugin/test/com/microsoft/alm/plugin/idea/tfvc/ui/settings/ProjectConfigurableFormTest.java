// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.tfvc.ui.settings;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.util.ui.UIUtil;
import com.microsoft.alm.plugin.external.tools.TfTool;
import com.microsoft.alm.plugin.services.PluginServiceProvider;
import com.microsoft.alm.plugin.services.PropertyService;
import org.apache.commons.lang.StringUtils;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import javax.swing.JSpinner;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class ProjectConfigurableFormTest {
    ProjectConfigurableForm form;

    @Mock
    Project mockProject;

    @Mock
    PluginServiceProvider mockPluginServiceProvider;

    @Mock
    PropertyService mockPropertyService;

    @Mock
    private MockedStatic<PluginServiceProvider> pluginServiceProviderStatic;

    @Before
    public void setUp() {
        when(mockPluginServiceProvider.getPropertyService()).thenReturn(mockPropertyService);
        //noinspection ResultOfMethodCallIgnored
        pluginServiceProviderStatic.when(PluginServiceProvider::getInstance).thenReturn(mockPluginServiceProvider);
        form = new ProjectConfigurableForm(mockProject);
    }

    @Test
    public void testLoad_TfCmdSaved() {
        when(mockPropertyService.getProperty(PropertyService.PROP_TF_HOME)).thenReturn("/path/to/saved/cmd/tf");

        form.load();
        assertEquals("/path/to/saved/cmd/tf", form.getCurrentExecutablePath());
    }

    @Test
    public void testLoad_TfDetected() {
        when(mockPropertyService.getProperty(PropertyService.PROP_TF_HOME)).thenReturn(StringUtils.EMPTY);
        try (var ignored = Mockito.mockStatic(TfTool.class)) {
            when(TfTool.tryDetectTf()).thenReturn("/path/to/detected/cmd/tf");

            form.load();
            assertEquals("/path/to/detected/cmd/tf", form.getCurrentExecutablePath());
        }
    }

    @Test
    public void testLoad_TfNotFound() {
        when(mockPropertyService.getProperty(PropertyService.PROP_TF_HOME)).thenReturn(StringUtils.EMPTY);
        try (var ignored = Mockito.mockStatic(TfTool.class)) {
            when(TfTool.tryDetectTf()).thenReturn(null);

            form.load();
            assertEquals(StringUtils.EMPTY, form.getCurrentExecutablePath());
        }
    }

    @Test
    public void testNotModifiedAfterOpening() {
        storeProperties();

        form.load();
        assertFalse(form.isModified());
    }

    @Test
    public void testResetReturnsToAppliedSettings() {
        final Map<String, String> properties = storeProperties();
        properties.put(PropertyService.PROP_TF_HOME, "/old/tf");
        form.load();
        final TextFieldWithBrowseButton path = UIUtil.findComponentOfType(form.getContentPane(), TextFieldWithBrowseButton.class);
        final JSpinner memoryLimit = UIUtil.findComponentOfType(form.getContentPane(), JSpinner.class);

        path.setText("/new/tf");
        memoryLimit.setValue(4096);
        assertTrue(form.isModified());
        form.apply();
        assertFalse(form.isModified());

        path.setText("/other/tf");
        memoryLimit.setValue(1024);
        assertTrue(form.isModified());
        form.reset();

        assertFalse(form.isModified());
        assertEquals("/new/tf", path.getText());
        assertEquals("/new/tf", properties.get(PropertyService.PROP_TF_HOME));
        assertEquals(4096, memoryLimit.getValue());
    }

    private Map<String, String> storeProperties() {
        final Map<String, String> properties = new HashMap<>();
        when(mockPropertyService.getProperty(anyString())).thenAnswer(invocation -> properties.get(invocation.<String>getArgument(0)));
        lenient().doAnswer(invocation -> properties.put(invocation.getArgument(0), invocation.getArgument(1)))
                .when(mockPropertyService).setProperty(anyString(), anyString());
        when(mockPropertyService.useReactiveClient()).thenCallRealMethod();
        lenient().doCallRealMethod().when(mockPropertyService).setUseReactiveClient(anyBoolean());
        return properties;
    }
}
