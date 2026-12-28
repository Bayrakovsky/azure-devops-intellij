// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.context;

import com.microsoft.alm.client.model.VssException;
import com.microsoft.alm.core.webapi.CoreHttpClient;
import com.microsoft.alm.plugin.authentication.AuthenticationInfo;
import com.microsoft.alm.plugin.context.rest.VstsHttpClient;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.services.IdeaCertificateService;
import com.microsoft.alm.plugin.services.HttpProxyService;
import com.microsoft.alm.plugin.services.PluginServiceProvider;
import com.sun.net.httpserver.HttpServer;
import org.glassfish.jersey.client.ClientProperties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import javax.ws.rs.client.Client;
import javax.ws.rs.core.Response;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.when;

/**
 * A connection has to be returned to the pool after an error of the server, too. There are only two connections per
 * server, so the third request used to wait for a free one forever.
 */
@RunWith(MockitoJUnitRunner.class)
public class RestClientHelperErrorsTest extends IdeaAbstractTest {
    private static final int REQUESTS = 5;
    private static final long TIMEOUT = 20_000;

    /** The client library asks for the list of resources at first. */
    private static final String RESOURCES = "{\"count\":1,\"value\":[{\"id\":\"603fe2ac-9723-48b9-88ad-09305aa6c6e1\","
            + "\"area\":\"core\",\"resourceName\":\"projects\",\"routeTemplate\":\"_apis/{resource}/{*projectId}\","
            + "\"resourceVersion\":2,\"minVersion\":\"1.0\",\"maxVersion\":\"3.0\",\"releasedVersion\":\"3.0\"}]}";

    @Mock
    private PluginServiceProvider provider;

    @Mock
    private MockedStatic<PluginServiceProvider> providerStatic;

    @Mock
    private HttpProxyService proxyService;

    private HttpServer server;
    private String serverUrl;
    private Client client;

    private volatile int status;
    private volatile String contentType;
    private volatile String body;

    @Before
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            final boolean isResourceList = "OPTIONS".equals(exchange.getRequestMethod());
            final byte[] content = (isResourceList ? RESOURCES : body).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", isResourceList ? "application/json" : contentType);
            exchange.sendResponseHeaders(isResourceList ? 200 : status, content.length == 0 ? -1 : content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        server.start();
        serverUrl = "http://localhost:" + server.getAddress().getPort() + "/tfs";

        // the static mock works on this thread only, a test with a timeout runs on another one
        providerStatic.when(PluginServiceProvider::getInstance).thenReturn(provider);
        when(provider.getHttpProxyService()).thenReturn(proxyService);
        when(provider.getCertificateService()).thenReturn(new IdeaCertificateService());
        client = RestClientHelper.getClient(
                ServerContext.Type.TFS, new AuthenticationInfo("user", "password", serverUrl, "user"));
    }

    @After
    public void tearDown() {
        client.close();
        server.stop(0);
    }

    @Test(timeout = TIMEOUT)
    public void missingResource() {
        respond(404, "text/html", "<html><body>Not found</body></html>");
        for (int i = 0; i < REQUESTS; i++) {
            assertEquals(404, getStatusCode());
        }
    }

    @Test(timeout = TIMEOUT)
    public void errorWithoutBody() {
        respond(503, "text/html", "");
        for (int i = 0; i < REQUESTS; i++) {
            assertEquals(503, getStatusCode());
        }
    }

    /** IIS answers with an HTML page if the password was changed. */
    @Test(timeout = TIMEOUT)
    public void rejectedPasswordInClientLibrary() {
        respond(401, "text/html", "<html><body>Unauthorized: Access is denied due to invalid credentials.</body></html>");
        final CoreHttpClient coreClient = new CoreHttpClient(client, URI.create(serverUrl));
        for (int i = 0; i < REQUESTS; i++) {
            assertThrows(VssException.class, coreClient::getProjects);
        }
    }

    /** The client library shows the message of the server. */
    @Test(timeout = TIMEOUT)
    public void messageOfServerIsKept() {
        respond(404, "application/json", "{\"message\":\"TF200016: The following project does not exist: Proj.\"}");
        for (int i = 0; i < REQUESTS; i++) {
            final Response response = client.target(serverUrl).request().get();
            assertEquals(404, response.getStatus());
            assertEquals(body, response.readEntity(String.class));
        }
    }

    @Test(timeout = TIMEOUT)
    public void successAfterErrors() {
        respond(500, "text/html", "<html><body>Error</body></html>");
        for (int i = 0; i < REQUESTS; i++) {
            assertEquals(500, getStatusCode());
        }
        respond(200, "text/plain", "answer");
        for (int i = 0; i < REQUESTS; i++) {
            assertEquals("answer", VstsHttpClient.sendRequest(client, serverUrl, String.class));
        }
    }

    /** A request must not wait forever if the network has disappeared, for example after the computer has slept. */
    @Test
    public void requestsHaveTimeouts() {
        assertTrue((Integer) client.getConfiguration().getProperty(ClientProperties.CONNECT_TIMEOUT) > 0);
        assertTrue((Integer) client.getConfiguration().getProperty(ClientProperties.READ_TIMEOUT) > 0);
    }

    private void respond(final int newStatus, final String newContentType, final String newBody) {
        status = newStatus;
        contentType = newContentType;
        body = newBody;
    }

    private int getStatusCode() {
        return assertThrows(VstsHttpClient.VstsHttpClientException.class,
                () -> VstsHttpClient.sendRequest(client, serverUrl, String.class)).getStatusCode();
    }
}
