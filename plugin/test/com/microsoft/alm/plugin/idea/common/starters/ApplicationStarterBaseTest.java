// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.idea.common.starters;

import com.intellij.ide.CliResult;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.settings.TeamServicesSettingsService;
import kotlin.coroutines.Continuation;
import org.apache.commons.lang.StringUtils;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(MockitoJUnitRunner.class)
public class ApplicationStarterBaseTest extends IdeaAbstractTest {
    public final String URI_ARG = "vsoi://checkout/?url=https://laa018-test.visualstudio.com/DefaultCollection/_git/TestProject&EncFormat=UTF8";
    public final String URI_MINUS_PREFIX = "checkout/?url=https://laa018-test.visualstudio.com/DefaultCollection/_git/TestProject&EncFormat=UTF8";
    public final String VALID_GIT_URL = "https://organization.visualstudio.com/DefaultCollection/_git/TestProject";
    public final String SUB_COMMAND = "checkout";
    private static final String FAILING_SUB_COMMAND = "fail";
    private static final String FAILURE = "The command has failed";
    private static final String USAGE = "Usage of the command";

    public List<String> processCommandArgs = Collections.emptyList();
    public String processUriArgs = StringUtils.EMPTY;

    @Mock
    public FileDocumentManager mockFileDocumentManager;

    @Mock
    public Application mockApplication;

    public TeamServicesSettingsService teamServicesSettingsService = new TeamServicesSettingsService();

    public ApplicationStarterBase starterBase = new ApplicationStarterBase() {
        @Override
        public String getUsageMessage() {
            return USAGE;
        }

        @Override
        protected void processCommand(final List<String> args) throws RuntimeException {
            if (args.contains(FAILING_SUB_COMMAND)) {
                throw new RuntimeException(FAILURE);
            }
            processCommandArgs = args;
        }

        @Override
        protected void processUri(final String uri) throws RuntimeException  {
            processUriArgs = uri;
        }
    };

    @Mock
    private Continuation<CliResult> mockContinuation;

    @Mock
    private MockedStatic<FileDocumentManager> fileDocumentManager;

    @Mock
    private MockedStatic<ApplicationManager> applicationManager;

    @Mock
    private MockedStatic<TeamServicesSettingsService> teamServicesSettingsServiceStatic;

    @Before
    public void setupLocalTests() {
        fileDocumentManager.when(FileDocumentManager::getInstance).thenReturn(mockFileDocumentManager);
        applicationManager.when(ApplicationManager::getApplication).thenReturn(mockApplication);
        teamServicesSettingsServiceStatic.when(TeamServicesSettingsService::getInstance)
                .thenReturn(teamServicesSettingsService);

        processCommandArgs = Collections.emptyList();
        processUriArgs  = StringUtils.EMPTY;
    }

    @Test
    public void testCheckArgumentsUriHappy() {
        List<String> args = Arrays.asList(ApplicationStarterBase.VSTS_COMMAND, URI_ARG);
        Assert.assertTrue(starterBase.checkArguments(args));
    }

    @Test
    public void testCheckArgumentsCommandsHappy() {
        List<String> args = Arrays.asList(ApplicationStarterBase.VSTS_COMMAND, SUB_COMMAND, VALID_GIT_URL);
        Assert.assertTrue(starterBase.checkArguments(args));
    }

    @Test
    public void testCheckArgumentsIncorrectCommand() {
        List<String> args = Arrays.asList("vstsssss", SUB_COMMAND, VALID_GIT_URL);
        Assert.assertFalse(starterBase.checkArguments(args));
    }

    @Test
    public void testCheckArgumentsIncorrectArgsNumber() {
        List<String> argsFew = Arrays.asList(ApplicationStarterBase.VSTS_COMMAND);
        Assert.assertFalse(starterBase.checkArguments(argsFew));
    }

    @Test
    public void testMainUriArgs() {
        List<String> args = Arrays.asList(ApplicationStarterBase.VSTS_COMMAND, URI_ARG);
        starterBase.main(args);
        Assert.assertEquals(URI_MINUS_PREFIX, processUriArgs);
        Assert.assertEquals(Collections.emptyList(), processCommandArgs);
    }

    @Test
    public void testRunningIdeUriArgs() {
        Assert.assertEquals(CliResult.OK, processExternalCommandLine(ApplicationStarterBase.VSTS_COMMAND, URI_ARG));
        Assert.assertEquals(URI_MINUS_PREFIX, processUriArgs);
        Assert.assertEquals(Collections.emptyList(), processCommandArgs);
    }

    @Test
    public void testRunningIdeCommandArgs() {
        Assert.assertEquals(CliResult.OK, processExternalCommandLine(ApplicationStarterBase.VSTS_COMMAND, SUB_COMMAND, VALID_GIT_URL));
        Assert.assertEquals(Arrays.asList(SUB_COMMAND, VALID_GIT_URL), processCommandArgs);
        Assert.assertEquals(StringUtils.EMPTY, processUriArgs);
    }

    @Test
    public void testRunningIdeWrongArgs() {
        final CliResult result = (CliResult) processExternalCommandLine(ApplicationStarterBase.VSTS_COMMAND);
        Assert.assertEquals(1, result.exitCode());
        Assert.assertEquals(USAGE, result.message());
    }

    @Test
    public void testRunningIdeFailure() {
        final CliResult result = (CliResult) processExternalCommandLine(ApplicationStarterBase.VSTS_COMMAND, FAILING_SUB_COMMAND);
        Assert.assertEquals(1, result.exitCode());
        Assert.assertTrue(result.message(), result.message().contains(FAILURE));
    }

    private Object processExternalCommandLine(final String... args) {
        return starterBase.processExternalCommandLine(Arrays.asList(args), null, mockContinuation);
    }

    @Test
    public void testMainCommandArgs() {
        List<String> args = Arrays.asList(ApplicationStarterBase.VSTS_COMMAND, SUB_COMMAND, VALID_GIT_URL);
        List<String> expectedParams = Arrays.asList(SUB_COMMAND, VALID_GIT_URL);
        starterBase.main(args);
        Assert.assertEquals(StringUtils.EMPTY, processUriArgs);
        Assert.assertEquals(expectedParams, processCommandArgs);
    }
}
