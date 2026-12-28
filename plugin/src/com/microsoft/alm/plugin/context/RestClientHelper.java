// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.context;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.jaxrs.json.JacksonJaxbJsonProvider;
import com.fasterxml.jackson.jaxrs.json.JacksonJsonProvider;
import com.microsoft.alm.plugin.authentication.AuthHelper;
import com.microsoft.alm.plugin.authentication.AuthenticationInfo;
import com.microsoft.alm.plugin.services.HttpProxyService;
import com.microsoft.alm.plugin.services.PluginServiceProvider;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.Credentials;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.client.CredentialsProvider;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.util.VersionInfo;
import org.glassfish.jersey.apache.connector.ApacheClientProperties;
import org.glassfish.jersey.apache.connector.ApacheConnectorProvider;
import org.glassfish.jersey.client.ClientConfig;
import org.glassfish.jersey.client.ClientProperties;
import org.glassfish.jersey.client.RequestEntityProcessing;
import org.glassfish.jersey.client.spi.ConnectorProvider;

import javax.ws.rs.client.Client;
import javax.ws.rs.client.ClientBuilder;
import javax.ws.rs.client.ClientRequestContext;
import javax.ws.rs.client.ClientRequestFilter;
import javax.ws.rs.client.ClientResponseContext;
import javax.ws.rs.client.ClientResponseFilter;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * JAXRS Rest Client helper
 */
public class RestClientHelper {
    /** Without the timeouts a request waits forever if the network has disappeared (VPN, sleeping computer). */
    static final int CONNECT_TIMEOUT_MS = 30 * 1000;
    static final int READ_TIMEOUT_MS = 100 * 1000;

    private static Client createNewClient(ClientConfig clientConfig) {
        return ClientBuilder.newBuilder()
                .withConfig(clientConfig)
                .sslContext(PluginServiceProvider.getInstance().getCertificateService().getSSLContext())
                .build();
    }

    public static Client getClient(final String serverUri, final String accessTokenValue) {
        final Credentials credentials = new UsernamePasswordCredentials("accessToken", accessTokenValue);
        final ClientConfig clientConfig = getClientConfig(ServerContext.Type.VSO_DEPLOYMENT, credentials, serverUri,
                PluginServiceProvider.getInstance().getHttpProxyService().useHttpProxy(serverUri));

        return createNewClient(clientConfig);
    }

    public static Client getClient(final ServerContext.Type type, final AuthenticationInfo authenticationInfo) {
        final ClientConfig clientConfig = getClientConfig(type, authenticationInfo,
                PluginServiceProvider.getInstance().getHttpProxyService().useHttpProxy(authenticationInfo.getServerUri()));
        return createNewClient(clientConfig);
    }

    public static ClientConfig getClientConfig(final ServerContext.Type type,
                                               final Credentials credentials,
                                               final String serverUri,
                                               final boolean includeProxySettings) {

        final CredentialsProvider credentialsProvider = new BasicCredentialsProvider();
        credentialsProvider.setCredentials(AuthScope.ANY, credentials);

        final ConnectorProvider connectorProvider = new ApacheConnectorProvider();
        // custom json provider ignores new fields that aren't recognized
        final JacksonJsonProvider jacksonJsonProvider = new JacksonJaxbJsonProvider()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        final ClientConfig clientConfig = new ClientConfig(jacksonJsonProvider).connectorProvider(connectorProvider);
        clientConfig.property(ApacheClientProperties.CREDENTIALS_PROVIDER, credentialsProvider);
        clientConfig.property(ClientProperties.REQUEST_ENTITY_PROCESSING, RequestEntityProcessing.BUFFERED);
        clientConfig.property(ClientProperties.CONNECT_TIMEOUT, CONNECT_TIMEOUT_MS);
        clientConfig.property(ClientProperties.READ_TIMEOUT, READ_TIMEOUT_MS);

        // For TFS OnPrem we only support NTLM authentication right now. Since 2016 servers support Basic as well,
        // we need to let the server and client negotiate the protocol instead of preemptively assuming Basic.
        // TODO: This prevents PATs from being used OnPrem. We need to fix this soon to support PATs onPrem.
        clientConfig.property(ApacheClientProperties.PREEMPTIVE_BASIC_AUTHENTICATION, type != ServerContext.Type.TFS);

        //Define a local HTTP proxy
        if (includeProxySettings) {
            final HttpProxyService proxyService = PluginServiceProvider.getInstance().getHttpProxyService();
            final String proxyUrl = proxyService.getProxyURL();
            clientConfig.property(ClientProperties.PROXY_URI, proxyUrl);
            if (proxyService.isAuthenticationRequired()) {
                // To work with authenticated proxies and TFS, we provide the proxy credentials if they are registered
                final AuthScope ntlmAuthScope =
                        new AuthScope(proxyService.getProxyHost(), proxyService.getProxyPort(),
                                AuthScope.ANY_REALM, AuthScope.ANY_SCHEME);
                credentialsProvider.setCredentials(ntlmAuthScope,
                        new UsernamePasswordCredentials(proxyService.getUserName(), proxyService.getPassword()));
            }
        }

        // register a filter to set the User Agent header
        clientConfig.register(new ClientRequestFilter() {
            @Override
            public void filter(final ClientRequestContext requestContext) throws IOException {
                // The default user agent is something like "Jersey/2.6"
                final String userAgent = VersionInfo.getUserAgent("Apache-HttpClient", "org.apache.http.client", HttpClientBuilder.class);
                // Finally, we can add the header
                requestContext.getHeaders().add(HttpHeaders.USER_AGENT, userAgent);
            }
        });
        clientConfig.register(new ErrorResponseFilter());

        return clientConfig;
    }

    public static ClientConfig getClientConfig(final ServerContext.Type type,
                                               final AuthenticationInfo authenticationInfo,
                                               final boolean includeProxySettings) {
        final Credentials credentials = AuthHelper.getCredentials(type, authenticationInfo);

        return getClientConfig(type, credentials, authenticationInfo.getServerUri(), includeProxySettings);
    }

    /**
     * Reads the answer of the server completely if it is an error. The client library of Microsoft closes such an answer
     * only if it is JSON, and a connection of an answer that was not closed never returns to the pool. There are only two
     * connections per server, so the third request would wait forever, for example after the password was changed.
     */
    private static class ErrorResponseFilter implements ClientResponseFilter {
        @Override
        public void filter(final ClientRequestContext requestContext, final ClientResponseContext responseContext) throws IOException {
            if (responseContext.getStatusInfo().getFamily() != Response.Status.Family.SUCCESSFUL && responseContext.hasEntity()) {
                try (final InputStream stream = responseContext.getEntityStream()) {
                    responseContext.setEntityStream(new ByteArrayInputStream(stream.readAllBytes()));
                }
            }
        }
    }
}
