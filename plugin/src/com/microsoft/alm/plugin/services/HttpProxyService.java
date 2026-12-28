// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.services;

/**
 * This service indicates if an http proxy is being used and provides authentication details if needed.
 */
public interface HttpProxyService {
    /**
     * @param serverUri the address to connect to: some addresses may be excluded from the use of the proxy.
     */
    boolean useHttpProxy(String serverUri);
    boolean isAuthenticationRequired();
    String getProxyURL();
    String getProxyHost();
    int getProxyPort();
    String getUserName();
    String getPassword();
}
