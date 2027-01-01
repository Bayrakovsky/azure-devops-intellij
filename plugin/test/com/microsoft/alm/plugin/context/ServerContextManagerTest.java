// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.context;

import com.microsoft.alm.common.ProjectState;
import com.microsoft.alm.core.webapi.CoreHttpClient;
import com.microsoft.alm.core.webapi.model.TeamProject;
import com.microsoft.alm.core.webapi.model.TeamProjectCollection;
import com.microsoft.alm.core.webapi.model.TeamProjectCollectionReference;
import com.microsoft.alm.core.webapi.model.TeamProjectReference;
import com.microsoft.alm.plugin.AbstractTest;
import com.microsoft.alm.plugin.authentication.AuthHelper;
import com.microsoft.alm.plugin.authentication.AuthenticationInfo;
import com.microsoft.alm.plugin.authentication.AuthenticationListener;
import com.microsoft.alm.plugin.authentication.AuthenticationProvider;
import com.microsoft.alm.plugin.context.rest.ConnectionData;
import com.microsoft.alm.plugin.context.rest.LocationServiceData;
import com.microsoft.alm.plugin.context.rest.ServiceDefinition;
import com.microsoft.alm.plugin.context.rest.VstsHttpClient;
import com.microsoft.alm.plugin.context.rest.VstsInfo;
import com.microsoft.alm.plugin.context.rest.VstsUserInfo;
import com.microsoft.alm.plugin.exceptions.TeamServicesException;
import com.microsoft.alm.sourcecontrol.webapi.GitHttpClient;
import com.microsoft.alm.sourcecontrol.webapi.model.GitRepository;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import javax.swing.SwingUtilities;
import javax.ws.rs.NotAuthorizedException;
import javax.ws.rs.client.Client;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class ServerContextManagerTest extends AbstractTest {

    @Test
    public void testEmptyManager() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertEquals(0, manager.getAllServerContexts().size());
        Assert.assertNull(manager.getLastUsedContext());
        manager.clearLastUsedContext();
        ServerContext context = manager.get("foo");
        Assert.assertNull(context);
        manager.remove("foo");
    }

    @Test
    public void testAdd() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertEquals(0, manager.getAllServerContexts().size());
        Assert.assertNull(manager.getLastUsedContext());
        ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server/path").build();
        manager.add(context);
        Assert.assertEquals(context, manager.getLastUsedContext());
        Assert.assertEquals(1, manager.getAllServerContexts().size());
        ServerContext _context = manager.get(context.getUri().toString());
        Assert.assertEquals(context, _context);

        // add a second context
        ServerContext context2 = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server2/path2").build();
        manager.add(context2);
        Assert.assertEquals(context2, manager.getLastUsedContext());
        Assert.assertEquals(2, manager.getAllServerContexts().size());
        ServerContext _context2 = manager.get(context2.getUri().toString());
        Assert.assertEquals(context2, _context2);

        // add a third context that has a very similar URI
        ServerContext context3 = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server2/path2/3").build();
        manager.add(context3);
        Assert.assertEquals(context3, manager.getLastUsedContext());
        Assert.assertEquals(3, manager.getAllServerContexts().size());
        ServerContext _context3 = manager.get(context3.getUri().toString());
        Assert.assertEquals(context3, _context3);
    }

    @Test
    public void testAddDuplicate() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertEquals(0, manager.getAllServerContexts().size());
        Assert.assertNull(manager.getLastUsedContext());
        ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server/path").build();
        manager.add(context);
        Assert.assertEquals(context, manager.getLastUsedContext());
        Assert.assertEquals(1, manager.getAllServerContexts().size());
        ServerContext _context = manager.get(context.getUri().toString());
        Assert.assertEquals(context, _context);

        // add a second context that has the SAME URI
        ServerContext context2 = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server/path").build();
        manager.add(context2);
        Assert.assertEquals(context2, manager.getLastUsedContext());
        Assert.assertEquals(1, manager.getAllServerContexts().size());
        ServerContext _context2 = manager.get(context2.getUri().toString());
        Assert.assertEquals(context2, _context2);
        Assert.assertNotEquals(context, _context2);

        // add a third with upper case URI
        ServerContext context3 = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("HTTP://SERVER/PATH").build();
        manager.add(context3);
        Assert.assertEquals(context3, manager.getLastUsedContext());
        Assert.assertEquals(1, manager.getAllServerContexts().size());
        ServerContext _context3 = manager.get(context3.getUri().toString());
        Assert.assertEquals(context3, _context3);
        Assert.assertNotEquals(context, _context3);
    }

    @Test
    public void testRemove() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertEquals(0, manager.getAllServerContexts().size());
        Assert.assertNull(manager.getLastUsedContext());
        ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server/path").build();
        manager.add(context);
        ServerContext context2 = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server2/path2").build();
        manager.add(context2);
        ServerContext context3 = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server2/path2/3").build();
        manager.add(context3);
        Assert.assertEquals(context3, manager.getLastUsedContext());
        Assert.assertEquals(3, manager.getAllServerContexts().size());

        // Remove context2 and make sure 1 and 3 are left
        manager.remove(context2.getUri().toString());
        Assert.assertEquals(2, manager.getAllServerContexts().size());
        ServerContext _context2 = manager.get(context2.getUri().toString());
        Assert.assertNull(_context2);
        ServerContext _context = manager.get(context.getUri().toString());
        Assert.assertEquals(context, _context);
        ServerContext _context3 = manager.get(context3.getUri().toString());
        Assert.assertEquals(context3, _context3);
        Assert.assertEquals(context3, manager.getLastUsedContext());

        // Remove 3 and assure 1 is left
        manager.remove(context3.getUri().toString());
        Assert.assertEquals(1, manager.getAllServerContexts().size());
        _context3 = manager.get(context3.getUri().toString());
        Assert.assertNull(_context3);
        _context = manager.get(context.getUri().toString());
        Assert.assertEquals(context, _context);
        Assert.assertNull(manager.getLastUsedContext());

        // Remove the last one and make sure they are all gone
        manager.remove(context.getUri().toString());
        Assert.assertEquals(0, manager.getAllServerContexts().size());
        _context = manager.get(context.getUri().toString());
        Assert.assertNull(_context);
        Assert.assertNull(manager.getLastUsedContext());

        // Make sure calling remove with null doesn't throw
        manager.remove(null);
    }

    @Test
    public void testValidateServerConnection_VSTS() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());

        ConnectionData connectionData = new ConnectionData();
        connectionData.setAuthenticatedUser(new VstsUserInfo());
        connectionData.setAuthorizedUser(new VstsUserInfo());
        connectionData.setInstanceId(UUID.randomUUID());
        connectionData.setLocationServiceData(new LocationServiceData());
        ServiceDefinition definition = new ServiceDefinition();
        definition.setServiceType("distributedtask");
        connectionData.getLocationServiceData().setServiceDefinitions(new ServiceDefinition[]{definition});

        try (MockedStatic<VstsHttpClient> vstsHttpClient = Mockito.mockStatic(VstsHttpClient.class)) {
            vstsHttpClient.when(
                            () -> VstsHttpClient.sendRequest(any(Client.class), anyString(), eq(ConnectionData.class)))
                    .thenReturn(connectionData);

            final Client client = Mockito.mock(Client.class);
            ServerContext context = new ServerContextBuilder().type(ServerContext.Type.VSO).uri("https://server.visualstudio.com").buildWithClient(client);

            // Make sure it doesn't throw for a 2015 server
            manager.validateServerConnection(context);
        }
    }

    @Test
    public void testValidateServerConnection_2015Server() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());

        ConnectionData connectionData = new ConnectionData();
        connectionData.setAuthenticatedUser(new VstsUserInfo());
        connectionData.setAuthorizedUser(new VstsUserInfo());
        connectionData.setInstanceId(UUID.randomUUID());
        connectionData.setLocationServiceData(new LocationServiceData());
        ServiceDefinition definition = new ServiceDefinition();
        definition.setServiceType("distributedtask");
        connectionData.getLocationServiceData().setServiceDefinitions(new ServiceDefinition[]{definition});

        try (MockedStatic<VstsHttpClient> vstsHttpClient = Mockito.mockStatic(VstsHttpClient.class)) {
            vstsHttpClient.when(
                            () -> VstsHttpClient.sendRequest(any(Client.class), anyString(), eq(ConnectionData.class)))
                    .thenReturn(connectionData);

            final Client client = Mockito.mock(Client.class);
            ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server/path").buildWithClient(client);

            // Make sure it doesn't throw for a 2015 server
            manager.validateServerConnection(context);
        }
    }

    @Test
    public void testValidateServerConnection_2013Server() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());

        ConnectionData connectionData = new ConnectionData();
        connectionData.setAuthenticatedUser(new VstsUserInfo());
        connectionData.setAuthorizedUser(new VstsUserInfo());
        connectionData.setInstanceId(UUID.randomUUID());
        connectionData.setLocationServiceData(new LocationServiceData());
        ServiceDefinition definition = new ServiceDefinition();
        definition.setServiceType("doesntExist");
        connectionData.getLocationServiceData().setServiceDefinitions(new ServiceDefinition[]{definition});

        try (MockedStatic<VstsHttpClient> vstsHttpClient = Mockito.mockStatic(VstsHttpClient.class)) {
            vstsHttpClient.when(
                            () -> VstsHttpClient.sendRequest(any(Client.class), anyString(), eq(ConnectionData.class)))
                    .thenReturn(connectionData);

            final Client client = Mockito.mock(Client.class);
            ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server/path").buildWithClient(client);

            // Make sure we get unsupported version
            try {
                manager.validateServerConnection(context);
                Assert.fail("should not get here");
            } catch (TeamServicesException ex) {
                Assert.assertEquals(TeamServicesException.KEY_TFS_UNSUPPORTED_VERSION, ex.getMessage());
            }
        }
    }

    @Test
    public void testValidateServerConnection_404() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());

        try (MockedStatic<VstsHttpClient> vstsHttpClient = Mockito.mockStatic(VstsHttpClient.class)) {
            vstsHttpClient.when(
                    () -> VstsHttpClient.sendRequest(any(Client.class), anyString(), eq(ConnectionData.class)))
                    .thenThrow(new VstsHttpClient.VstsHttpClientException(404, "message", null));

            final Client client = Mockito.mock(Client.class);
            ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server/path").buildWithClient(client);

            // Make sure we get unsupported version
            try {
                manager.validateServerConnection(context);
                Assert.fail("should not get here");
            } catch (TeamServicesException ex) {
                Assert.assertEquals(TeamServicesException.KEY_TFS_UNSUPPORTED_VERSION, ex.getMessage());
            }
        }
    }

    @Test
    public void testValidateServerConnection_justVSTSRemoteURL() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());

        ConnectionData connectionData = new ConnectionData();
        connectionData.setAuthenticatedUser(new VstsUserInfo());
        connectionData.setAuthorizedUser(new VstsUserInfo());
        connectionData.setInstanceId(UUID.randomUUID());
        connectionData.setLocationServiceData(new LocationServiceData());
        ServiceDefinition definition = new ServiceDefinition();
        definition.setServiceType("distributedtask");
        connectionData.getLocationServiceData().setServiceDefinitions(new ServiceDefinition[]{definition});

        try (MockedStatic<VstsHttpClient> vstsHttpClient = Mockito.mockStatic(VstsHttpClient.class)) {
            vstsHttpClient.when(
                    () -> VstsHttpClient.sendRequest(any(Client.class), anyString(), eq(ConnectionData.class)))
                    .thenReturn(connectionData);

            final TeamProjectCollection collection = new TeamProjectCollection();
            collection.setName("coll1");
            collection.setId(UUID.randomUUID());
            collection.setUrl("https://server.visualstudio.com/coll1");
            final GitRepository repo = new GitRepository();
            repo.setName("repo1");
            final Client client = Mockito.mock(Client.class);
            ServerContext context = new ServerContextBuilder().type(ServerContext.Type.VSO).uri("https://server.visualstudio.com/project/_git/repo").buildWithClient(client);
            final GitHttpClient gitHttpClient = Mockito.mock(GitHttpClient.class);
            when(gitHttpClient.getRepository(anyString(), anyString())).thenReturn(repo);
            final CoreHttpClient coreHttpClient = Mockito.mock(CoreHttpClient.class);
            when(coreHttpClient.getProjectCollection(anyString())).thenReturn(collection);
            final MyValidator myValidator = new MyValidator(context, gitHttpClient, coreHttpClient, collection);


            // test the code path when we just provide the remote URL
            manager.validateServerConnection(context, myValidator);
        }
    }

    @Test
    public void testValidateServerConnection_justTFSRemoteURL() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());

        ConnectionData connectionData = new ConnectionData();
        connectionData.setAuthenticatedUser(new VstsUserInfo());
        connectionData.setAuthorizedUser(new VstsUserInfo());
        connectionData.setInstanceId(UUID.randomUUID());
        connectionData.setLocationServiceData(new LocationServiceData());
        ServiceDefinition definition = new ServiceDefinition();
        definition.setServiceType("distributedtask");
        connectionData.getLocationServiceData().setServiceDefinitions(new ServiceDefinition[]{definition});

        try (MockedStatic<VstsHttpClient> vstsHttpClient = Mockito.mockStatic(VstsHttpClient.class)) {
            vstsHttpClient.when(
                            () -> VstsHttpClient.sendRequest(any(Client.class), anyString(), eq(ConnectionData.class)))
                    .thenReturn(connectionData);

            final TeamProjectCollection collection = new TeamProjectCollection();
            collection.setName("coll1");
            collection.setId(UUID.randomUUID());
            collection.setUrl("https://server:8080/coll1");
            final GitRepository repo = new GitRepository();
            repo.setName("repo1");
            final Client client = Mockito.mock(Client.class);
            ServerContext context = new ServerContextBuilder().type(ServerContext.Type.VSO).uri("https://server:8080/project/_git/repo").buildWithClient(client);
            final GitHttpClient gitHttpClient = Mockito.mock(GitHttpClient.class);
            when(gitHttpClient.getRepository(anyString(), anyString())).thenReturn(repo);
            final CoreHttpClient coreHttpClient = Mockito.mock(CoreHttpClient.class);
            final MyValidator myValidator = new MyValidator(context, gitHttpClient, coreHttpClient, collection);


            // test the code path when we just provide the remote URL
            manager.validateServerConnection(context, myValidator);
        }
    }

    @Test
    public void testValidateGitUrl() {
        final Client client = Mockito.mock(Client.class);
        final ServerContext context = new ServerContextBuilder().type(ServerContext.Type.VSO).uri("https://dev.azure.com/username").buildWithClient(client);
        final ServerContextManager.Validator validator = new ServerContextManager.Validator(context);

        // We should test that the actual API URL used for VstsInto retrieval doesn't contain a user name; otherwise the
        // HTTP client will use wrong credentials.
        final String serverUrl = "https://dev.azure.com/username";
        final String repositoryUrl = "https://username@dev.azure.com/username/projectname/_git/repositoryname";
        final String repositoryInfoApiUrl = "https://dev.azure.com/username/projectname/_git/repositoryname/vsts/info";

        final GitRepository repository = new GitRepository();
        repository.setRemoteUrl(repositoryUrl);
        repository.setProjectReference(new TeamProjectReference());
        final VstsInfo vstsInfo = new VstsInfo();
        vstsInfo.setServerUrl(serverUrl);
        vstsInfo.setCollectionReference(new TeamProjectCollectionReference());
        vstsInfo.setRepository(repository);

        try (MockedStatic<VstsHttpClient> vstsHttpClient = Mockito.mockStatic(VstsHttpClient.class)) {
            vstsHttpClient.when(() -> VstsHttpClient.sendRequest(client, repositoryInfoApiUrl, VstsInfo.class)).thenReturn(vstsInfo);

            Assert.assertTrue(validator.validateGitUrl(repositoryUrl));
            Assert.assertEquals("https://dev.azure.com/username", validator.getServerUrl());
        }
    }

    @Test
    public void activeTfsContext() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());
        ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri("http://server/path").build();
        manager.add(context);
        Assert.assertEquals(context, manager.getLastUsedContext());
        Assert.assertTrue(manager.lastUsedContextIsTFS());
        Assert.assertFalse(manager.lastUsedContextIsEmpty());

        manager.clearLastUsedContext();
        Assert.assertNull(manager.getLastUsedContext());
        Assert.assertTrue(manager.lastUsedContextIsEmpty());
        Assert.assertFalse(manager.lastUsedContextIsTFS());
    }

    @Test
    public void activeVsoContext() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());
        ServerContext context = new ServerContextBuilder().type(ServerContext.Type.VSO).uri("http://server/path").build();
        manager.add(context);
        Assert.assertEquals(context, manager.getLastUsedContext());

        manager.clearLastUsedContext();
        Assert.assertNull(manager.getLastUsedContext());

        ServerContext context2 = new ServerContextBuilder().type(ServerContext.Type.VSO_DEPLOYMENT).build();
        try {
            manager.add(context2);
        } catch (AssertionError ex) { /* correct */ }
    }

    @Test
    public void getServerContext() {
        ServerContextManager manager = new ServerContextManager();
        String uri = "http://server/path";
        Assert.assertNull(manager.getLastUsedContext());
        ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri(uri).build();
        manager.add(context);

        ServerContext testContext = manager.get(uri);
        Assert.assertNotNull(testContext);
        Assert.assertEquals(uri, testContext.getUri().toString().toLowerCase());

        Collection<ServerContext> contexts = manager.getAllServerContexts();
        Assert.assertEquals(1, contexts.size());
        Assert.assertEquals(uri, contexts.iterator().next().getUri().toString().toLowerCase());
    }

    @Test
    public void clearServerContext() {
        ServerContextManager manager = new ServerContextManager();
        String uri = "http://server/path";
        Assert.assertNull(manager.getLastUsedContext());
        ServerContext context = new ServerContextBuilder().type(ServerContext.Type.TFS).uri(uri).build();
        manager.add(context);

        manager.remove(uri);
        Assert.assertNull(manager.getLastUsedContext());
        ServerContext testContext = manager.get(uri);
        Assert.assertNull(testContext);
    }

    /**
     * This test avoids the problems with authenticating by asking for the context
     * that is already the active context.
     */
    @Test
    public void getAuthenticatedContext_simplest() {
        ServerContextManager manager = new ServerContextManager();
        Assert.assertNull(manager.getLastUsedContext());

        URI gitUri = URI.create("http://server/_git/repo1");
        AuthenticationInfo info = new AuthenticationInfo("", "", "", "");
        TeamProjectCollectionReference collection = new TeamProjectCollectionReference();
        TeamProjectReference project = new TeamProjectReference();
        GitRepository repo = new GitRepository();
        repo.setRemoteUrl(gitUri.toString());
        ServerContext context = new ServerContext(ServerContext.Type.TFS, info, UUID.randomUUID(), gitUri, gitUri, null, collection, project, repo);
        manager.add(context);

        ServerContext testContext = manager.getAuthenticatedContext(gitUri.toString(), true);
        Assert.assertNotNull(testContext);
        Assert.assertEquals(gitUri, testContext.getUri());
    }

    @Test
    public void testUpdateAuthenticationInfo() {
        String serverURL1 = "http://server:8080/project";
        String serverURL2 = "http://server2:8080/project";
        String serverURL3 = "http://server:8080/project/_git/repo";

        AuthenticationInfo authInfo = new AuthenticationInfo("user", "pass", serverURL1, "user");
        try (MockedStatic<AuthHelper> authHelper = Mockito.mockStatic(AuthHelper.class)) {
            authHelper.when(
                    () -> AuthHelper.getAuthenticationInfoSynchronously(any(AuthenticationProvider.class), anyString()))
                    .thenReturn(authInfo);

            ServerContextManager manager = new ServerContextManager();
            AuthenticationInfo authInfo1 = new AuthenticationInfo("user1", "pass1", serverURL1, "user1");
            ServerContext context1 = new ServerContext(ServerContext.Type.TFS, authInfo1, UUID.randomUUID(), URI.create(serverURL1), URI.create(serverURL1), null, null, null, null);
            AuthenticationInfo authInfo2 = new AuthenticationInfo("user2", "pass2", serverURL2, "user2");
            ServerContext context2 = new ServerContext(ServerContext.Type.TFS, authInfo2, UUID.randomUUID(), URI.create(serverURL2), URI.create(serverURL2), null, null, null, null);
            ServerContext context3 = new ServerContext(ServerContext.Type.TFS, authInfo1, UUID.randomUUID(), URI.create(serverURL3), URI.create(serverURL1), null, null, null, null);

            manager.add(context1);
            manager.add(context2);
            manager.add(context3);
            Assert.assertEquals(3, manager.getAllServerContexts().size());

            manager.updateAuthenticationInfo(serverURL1);
            Assert.assertEquals(3, manager.getAllServerContexts().size());
            Assert.assertEquals(authInfo, manager.get(serverURL1).getAuthenticationInfo());
            Assert.assertNotEquals(authInfo, manager.get(serverURL2).getAuthenticationInfo());
            Assert.assertEquals(authInfo, manager.get(serverURL3).getAuthenticationInfo());
        }
    }

    /** Two open projects of one collection must not push each other out and be validated again before every operation. */
    @Test
    public void createContextFromTfvcServerUrl_twoTeamProjectsOfOneCollection() {
        final URI uri = URI.create("http://server:8080/tfs/collection");
        final AuthenticationInfo info = new AuthenticationInfo("user", "pass", uri.toString(), "user");
        final TfvcManager manager = new TfvcManager();
        manager.add(createTfvcContext(uri, info, "First"));

        final ServerContext second = manager.createContextFromTfvcServerUrl(uri, "Second", false);
        final ServerContext first = manager.createContextFromTfvcServerUrl(uri, "First", false);

        Assert.assertEquals("Second", second.getTeamProjectReference().getName());
        Assert.assertEquals("First", first.getTeamProjectReference().getName());
        Assert.assertSame(second, manager.createContextFromTfvcServerUrl(uri, "second", false));
        Assert.assertSame(first, manager.createContextFromTfvcServerUrl(uri, "First", false));
        Assert.assertEquals("Only the second project had to be checked on the server", 1, manager.validations);
    }

    @Test
    public void createContextFromTfvcServerUrl_newCredentialsAreUsed() {
        final URI uri = URI.create("http://server:8080/tfs/collection");
        final TfvcManager manager = new TfvcManager();
        manager.add(createTfvcContext(uri, new AuthenticationInfo("user", "old", uri.toString(), "user"), "First"));
        manager.createContextFromTfvcServerUrl(uri, "Second", false);
        manager.createContextFromTfvcServerUrl(uri, "First", false);

        final AuthenticationInfo newInfo = new AuthenticationInfo("user", "new", uri.toString(), "user");
        manager.add(createTfvcContext(uri, newInfo, "First"));

        Assert.assertSame(newInfo, manager.createContextFromTfvcServerUrl(uri, "Second", false).getAuthenticationInfo());
        Assert.assertSame(newInfo, manager.createContextFromTfvcServerUrl(uri, "First", false).getAuthenticationInfo());
    }

    /** A workspace may map the whole collection, then the IDE project does not belong to one team project. */
    @Test
    public void createContextFromTfvcServerUrl_noTeamProject() {
        final URI uri = URI.create("http://server:8080/tfs/collection");
        final AuthenticationInfo info = new AuthenticationInfo("user", "pass", uri.toString(), "user");
        final TfvcManager manager = new TfvcManager();
        final ServerContext context = createTfvcContext(uri, info, "First");
        manager.add(context);

        Assert.assertSame(context, manager.createContextFromTfvcServerUrl(uri, "", false));
        Assert.assertEquals(0, manager.validations);
    }

    /** Several threads need the server when a project is opened, but the user has to see only one window. */
    @Test
    public void createContextFromTfvcServerUrl_userIsAskedOnlyOnce() throws Exception {
        final URI uri = URI.create("http://server:8080/tfs/collection");
        final AuthenticationInfo info = new AuthenticationInfo("user", "pass", uri.toString(), "user");
        final SignInManager manager = new SignInManager(info);

        final List<ServerContext> contexts = manager.runInTwoThreads(() -> manager.createContextFromTfvcServerUrl(uri, "First", true));

        Assert.assertEquals(1, manager.windows.get());
        Assert.assertSame(info, contexts.get(0).getAuthenticationInfo());
        Assert.assertSame(contexts.get(0), contexts.get(1));
    }

    @Test
    public void createContextFromTfvcServerUrl_refusalIsValidForWaitingThreads() throws Exception {
        final URI uri = URI.create("http://server:8080/tfs/collection");
        final SignInManager manager = new SignInManager(null);

        final List<ServerContext> contexts = manager.runInTwoThreads(() -> manager.createContextFromTfvcServerUrl(uri, "First", true));

        Assert.assertEquals(1, manager.windows.get());
        Assert.assertEquals(Arrays.asList(null, null), contexts);

        // The next operation of the user asks again
        Assert.assertNull(manager.createContextFromTfvcServerUrl(uri, "First", true));
        Assert.assertEquals(2, manager.windows.get());
    }

    @Test
    public void updateAuthenticationInfo_userIsAskedOnlyOnce() throws Exception {
        final URI uri = URI.create("http://server:8080/tfs/collection");
        final AuthenticationInfo newInfo = new AuthenticationInfo("user", "new", uri.toString(), "user");
        final SignInManager manager = new SignInManager(newInfo);
        manager.add(createTfvcContext(uri, new AuthenticationInfo("user", "old", uri.toString(), "user"), "First"));

        final List<ServerContext> contexts = manager.runInTwoThreads(() -> manager.updateAuthenticationInfo(uri.toString()));

        Assert.assertEquals(1, manager.windows.get());
        Assert.assertSame(newInfo, contexts.get(0).getAuthenticationInfo());
        Assert.assertSame(newInfo, contexts.get(1).getAuthenticationInfo());
    }

    @Test
    public void getAuthenticationInfo_differentServersDoNotWaitForEachOther() throws Exception {
        final AuthenticationInfo info = new AuthenticationInfo("user", "pass", "http://server", "user");
        final SignInManager manager = new SignInManager(info);
        final AtomicInteger number = new AtomicInteger();

        manager.runInTwoThreads(() -> manager.getAuthenticationInfo(URI.create("http://server" + number.incrementAndGet()), true));

        Assert.assertEquals(2, manager.windows.get());
        Assert.assertEquals(2, manager.windowsAtOnce.get());
    }

    /** The window is shown by another thread, which would wait for the UI thread forever. */
    @Test(timeout = 30000)
    public void getAuthenticationInfo_uiThreadDoesNotWaitForTheUser() throws Exception {
        final URI uri = URI.create("http://server:8080/tfs/collection");
        final AuthenticationInfo info = new AuthenticationInfo("user", "pass", uri.toString(), "user");
        final SignInManager manager = new SignInManager(info);

        final FutureTask<AuthenticationInfo> request = new FutureTask<>(() -> manager.getAuthenticationInfo(uri, true));
        SwingUtilities.invokeAndWait(request);

        Assert.assertNull(request.get());
        Assert.assertEquals(0, manager.windows.get());
    }

    @Test
    public void getAuthenticationInfo_addressWithoutScheme() {
        final AuthenticationInfo info = new AuthenticationInfo("user", "pass", "server", "user");

        Assert.assertSame(info, new SignInManager(info).getAuthenticationInfo(URI.create("server"), true));
    }

    private static ServerContext createTfvcContext(final URI uri, final AuthenticationInfo info, final String teamProjectName) {
        final TeamProjectCollectionReference collection = new TeamProjectCollectionReference();
        collection.setName("collection");
        return new ServerContextBuilder().type(ServerContext.Type.TFS).uri(uri).authentication(info).userId(UUID.randomUUID())
                .collection(collection).teamProject(createProject(teamProjectName)).build();
    }

    /** Shows a "window" that the user answers as soon as both threads of the test wait. */
    private static class SignInManager extends TfvcManager implements AuthenticationProvider {
        private final AuthenticationInfo answer;
        private final AtomicInteger windows = new AtomicInteger();
        private final AtomicInteger openWindows = new AtomicInteger();
        private final AtomicInteger windowsAtOnce = new AtomicInteger();
        private volatile List<Thread> threads = Collections.emptyList();

        private SignInManager(final AuthenticationInfo answer) {
            this.answer = answer;
        }

        private <T> List<T> runInTwoThreads(final Callable<T> request) throws Exception {
            final FutureTask<T> first = new FutureTask<>(request);
            final FutureTask<T> second = new FutureTask<>(request);
            threads = Arrays.asList(new Thread(first), new Thread(second));
            for (final Thread thread : threads) {
                thread.setDaemon(true);
                thread.start();
            }

            final T firstResult = first.get(30, TimeUnit.SECONDS);
            final T secondResult = second.get(30, TimeUnit.SECONDS);
            threads = Collections.emptyList();
            return Arrays.asList(firstResult, secondResult);
        }

        @Override
        public AuthenticationProvider getAuthenticationProvider(final String url) {
            return this;
        }

        @Override
        public void authenticateAsync(final String serverUri, final AuthenticationListener listener) {
            windows.incrementAndGet();
            windowsAtOnce.accumulateAndGet(openWindows.incrementAndGet(), Math::max);
            final Thread window = new Thread(() -> {
                final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < end && !threads.stream().allMatch(SignInManager::isWaiting)) {
                    Thread.yield();
                }
                openWindows.decrementAndGet();
                listener.authenticated(answer, null);
            });
            window.setDaemon(true);
            window.start();
        }

        /** Waits for the answer to its own window or to the window of the other thread. */
        private static boolean isWaiting(final Thread thread) {
            final Thread.State state = thread.getState();
            return state == Thread.State.TERMINATED
                    || (state == Thread.State.WAITING || state == Thread.State.TIMED_WAITING)
                    && Arrays.stream(thread.getStackTrace()).map(StackTraceElement::getClassName)
                    .anyMatch(name -> name.equals(ReentrantLock.class.getName()) || name.equals(AuthHelper.class.getName()));
        }

        @Override
        public AuthenticationInfo getAuthenticationInfo(final String serverUri) {
            return null;
        }

        @Override
        public boolean isAuthenticated(final String serverUri) {
            return false;
        }

        @Override
        public void clearAuthenticationDetails(final String serverUri) {
        }
    }

    private static class TfvcManager extends ServerContextManager {
        private int validations;

        @Override
        public ServerContext validateServerConnection(final ServerContext context) {
            validations++;
            final ServerContext validated = createTfvcContext(
                    context.getUri(), context.getAuthenticationInfo(), context.getTeamProjectReference().getName());
            add(validated);
            return validated;
        }
    }

    @Test
    public void getProjectFromServer_directLookup() {
        final CoreHttpClient coreHttpClient = Mockito.mock(CoreHttpClient.class);
        final TeamProject project = createProject("Proj001");
        when(coreHttpClient.getProject("Proj001")).thenReturn(project);

        final TeamProjectReference result = getProjectFromServer(coreHttpClient, "Proj001");

        Assert.assertSame(project, result);
        Mockito.verify(coreHttpClient, Mockito.never()).getProjects(any(), anyInt(), anyInt());
    }

    @Test
    public void getProjectFromServer_fallsBackToAllPagesOfProjectList() {
        final CoreHttpClient coreHttpClient = Mockito.mock(CoreHttpClient.class);
        when(coreHttpClient.getProject("Proj001")).thenThrow(new RuntimeException("not found"));
        final List<TeamProjectReference> firstPage = new ArrayList<TeamProjectReference>();
        for (int i = 0; i < 100; i++) {
            firstPage.add(createProject("Other" + i));
        }
        final TeamProjectReference project = createProject("PROJ001");
        when(coreHttpClient.getProjects(eq(ProjectState.WELL_FORMED), eq(100), eq(0))).thenReturn(firstPage);
        when(coreHttpClient.getProjects(eq(ProjectState.WELL_FORMED), eq(100), eq(100))).thenReturn(Arrays.asList(createProject("Other100"), project));

        final TeamProjectReference result = getProjectFromServer(coreHttpClient, "Proj001");

        Assert.assertSame(project, result);
    }

    @Test
    public void getProjectFromServer_notFound() {
        final CoreHttpClient coreHttpClient = Mockito.mock(CoreHttpClient.class);
        when(coreHttpClient.getProject("Proj001")).thenThrow(new RuntimeException("not found"));
        when(coreHttpClient.getProjects(eq(ProjectState.WELL_FORMED), eq(100), eq(0))).thenReturn(Collections.singletonList(createProject("Other")));

        Assert.assertNull(getProjectFromServer(coreHttpClient, "Proj001"));
        Mockito.verify(coreHttpClient, Mockito.times(1)).getProjects(any(), anyInt(), anyInt());
    }

    @Test
    public void getProjectFromServer_emptyName() {
        final CoreHttpClient coreHttpClient = Mockito.mock(CoreHttpClient.class);

        Assert.assertNull(getProjectFromServer(coreHttpClient, ""));
        Mockito.verifyNoInteractions(coreHttpClient);
    }

    @Test
    public void getProjectFromServer_rethrowsAuthorizationError() {
        final CoreHttpClient coreHttpClient = Mockito.mock(CoreHttpClient.class);
        final NotAuthorizedException error = new NotAuthorizedException("Unauthorized user");
        when(coreHttpClient.getProject("Proj001")).thenThrow(error);

        try {
            getProjectFromServer(coreHttpClient, "Proj001");
            Assert.fail("NotAuthorizedException expected");
        } catch (NotAuthorizedException e) {
            Assert.assertSame(error, e);
        }
        Mockito.verify(coreHttpClient, Mockito.never()).getProjects(any(), anyInt(), anyInt());
    }

    private static TeamProjectReference getProjectFromServer(final CoreHttpClient coreHttpClient, final String teamProjectName) {
        final ServerContext context = Mockito.mock(ServerContext.class);
        final ServerContextManager.Validator validator = new ServerContextManager.Validator(context) {
            @Override
            protected CoreHttpClient getCoreHttpClient(Client jaxrsClient, URI baseUrl) {
                return coreHttpClient;
            }
        };
        return validator.getProjectFromServer(context, URI.create("http://server:8080/tfs/collection"), teamProjectName);
    }

    private static TeamProject createProject(final String name) {
        final TeamProject project = new TeamProject();
        project.setId(UUID.randomUUID());
        project.setName(name);
        return project;
    }

    private class MyValidator extends ServerContextManager.Validator {

        final GitHttpClient gitHttpClient;
        final CoreHttpClient coreHttpClient;
        final TeamProjectCollection collection;

        public MyValidator(final ServerContext context, final GitHttpClient gitHttpClient, final CoreHttpClient coreHttpClient, final TeamProjectCollection collection) {
            super(context);
            this.gitHttpClient = gitHttpClient;
            this.coreHttpClient = coreHttpClient;
            this.collection = collection;
        }

        @Override
        protected GitHttpClient getGitHttpClient(Client jaxrsClient, URI baseUrl) {
            return gitHttpClient;
        }

        @Override
        protected CoreHttpClient getCoreHttpClient(Client jaxrsClient, URI baseUrl) {
            return coreHttpClient;
        }

        @Override
        protected TeamProjectCollection getCollectionFromServer(ServerContext context, String collectionName) {
            return collection;
        }
    }
}
