// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.context;

import com.intellij.util.net.ProxyConfiguration;
import com.intellij.util.net.ProxySettings;
import com.microsoft.alm.plugin.authentication.AuthenticationInfo;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.idea.common.services.HttpProxyServiceImpl;
import com.microsoft.alm.plugin.idea.common.services.IdeaCertificateService;
import com.microsoft.alm.plugin.services.PluginServiceProvider;
import org.glassfish.jersey.client.ClientProperties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

import javax.ws.rs.client.Client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class RestClientHelperProxyTest extends IdeaAbstractTest {
    @Mock
    private PluginServiceProvider provider;

    @Mock
    private MockedStatic<PluginServiceProvider> providerStatic;

    private ProxyConfiguration originalConfiguration;

    @Before
    public void setUp() {
        providerStatic.when(PluginServiceProvider::getInstance).thenReturn(provider);
        when(provider.isInsideIDE()).thenReturn(true);
        when(provider.getHttpProxyService()).thenReturn(new HttpProxyServiceImpl());
        when(provider.getCertificateService()).thenReturn(new IdeaCertificateService());

        originalConfiguration = ProxySettings.getInstance().getProxyConfiguration();
        ProxySettings.getInstance().setProxyConfiguration(ProxyConfiguration.proxy(
                ProxyConfiguration.ProxyProtocol.HTTP, "proxy.example.com", 3128, "localhost, *.corp.example.com"));
    }

    @After
    public void tearDown() {
        ProxySettings.getInstance().setProxyConfiguration(originalConfiguration);
    }

    @Test
    public void proxyIsUsed() {
        assertEquals("http://proxy.example.com:3128", getProxy("https://dev.azure.com/organization"));
        assertEquals("http://proxy.example.com:3128", getProxy("https://dev.azure.com/organization/team project"));
    }

    @Test
    public void exceptionsAreReachedDirectly() {
        assertNull(getProxy("http://tfs.corp.example.com:8080/tfs/DefaultCollection"));
        assertNull(getProxy("http://tfs.corp.example.com:8080/tfs/DefaultCollection/team project"));
        assertNull(getProxy("http://localhost:8080/tfs"));
    }

    private static Object getProxy(final String serverUri) {
        final Client client = RestClientHelper.getClient(ServerContext.Type.TFS,
                new AuthenticationInfo("user", "password", serverUri, "user"));
        try {
            return client.getConfiguration().getProperty(ClientProperties.PROXY_URI);
        } finally {
            client.close();
        }
    }
}
