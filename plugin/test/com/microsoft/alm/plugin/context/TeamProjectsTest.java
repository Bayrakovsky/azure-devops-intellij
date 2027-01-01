// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.context;

import com.microsoft.alm.core.webapi.CoreHttpClient;
import com.microsoft.alm.core.webapi.model.TeamProjectReference;
import com.microsoft.alm.plugin.authentication.AuthenticationInfo;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.services.IdeaCertificateService;
import com.microsoft.alm.plugin.services.HttpProxyService;
import com.microsoft.alm.plugin.services.PluginServiceProvider;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import javax.ws.rs.client.Client;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.when;

/**
 * Uses the real client library: it checks the parameters before it sends a request, a mock of it accepts everything.
 */
@RunWith(MockitoJUnitRunner.class)
public class TeamProjectsTest extends IdeaAbstractTest {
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

    private final List<Map<String, String>> requests = new CopyOnWriteArrayList<>();

    private HttpServer server;
    private Client client;
    private CoreHttpClient coreClient;

    private volatile int projectCount;

    @Before
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            final String answer = "OPTIONS".equals(exchange.getRequestMethod())
                    ? RESOURCES
                    : getProjects(exchange.getRequestURI());
            final byte[] content = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        server.start();
        final String serverUrl = "http://localhost:" + server.getAddress().getPort() + "/tfs/collection";

        // the static mock works on this thread only, a test with a timeout runs on another one
        providerStatic.when(PluginServiceProvider::getInstance).thenReturn(provider);
        when(provider.getHttpProxyService()).thenReturn(proxyService);
        when(provider.getCertificateService()).thenReturn(new IdeaCertificateService());
        client = RestClientHelper.getClient(
                ServerContext.Type.TFS, new AuthenticationInfo("user", "password", serverUrl, "user"));
        coreClient = new CoreHttpClient(client, URI.create(serverUrl));
    }

    @After
    public void tearDown() {
        client.close();
        server.stop(0);
    }

    @Test(timeout = TIMEOUT)
    public void allPagesAreLoaded() {
        projectCount = 101;

        assertEquals(getNames(0, 101), getLoadedNames());
        assertEquals(Arrays.asList(getPageParameters(0), getPageParameters(100)), requests);
    }

    @Test(timeout = TIMEOUT)
    public void fewProjectsNeedOneRequest() {
        projectCount = 3;

        assertEquals(getNames(0, 3), getLoadedNames());
        assertEquals(Collections.singletonList(getPageParameters(0)), requests);
    }

    @Test(timeout = TIMEOUT)
    public void noProjects() {
        assertEquals(Collections.emptyList(), getLoadedNames());
    }

    private List<String> getLoadedNames() {
        return TeamProjects.getAll(coreClient).stream().map(TeamProjectReference::getName).collect(Collectors.toList());
    }

    private static List<String> getNames(final int from, final int to) {
        return IntStream.range(from, to).mapToObj(i -> "Project" + i).collect(Collectors.toList());
    }

    private static Map<String, String> getPageParameters(final int skip) {
        final Map<String, String> parameters = new TreeMap<>();
        parameters.put("stateFilter", "wellFormed");
        parameters.put("$top", "100");
        parameters.put("$skip", Integer.toString(skip));
        return parameters;
    }

    private String getProjects(final URI uri) {
        final Map<String, String> parameters = new TreeMap<>();
        for (final String parameter : uri.getQuery().split("&")) {
            final String[] parts = parameter.split("=", 2);
            parameters.put(parts[0], parts[1]);
        }
        requests.add(parameters);

        final int from = Integer.parseInt(parameters.get("$skip"));
        final int to = Math.min(projectCount, from + Integer.parseInt(parameters.get("$top")));
        final List<String> names = getNames(from, to);
        return names.stream()
                .map(name -> "{\"id\":\"11111111-1111-1111-1111-111111111111\",\"name\":\"" + name + "\",\"state\":\"wellFormed\"}")
                .collect(Collectors.joining(",", "{\"count\":" + names.size() + ",\"value\":[", "]}"));
    }
}
