// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.reactive;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.SystemInfo;
import com.microsoft.alm.plugin.idea.IdeaAbstractTest;
import com.microsoft.alm.plugin.services.PropertyService;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.Silent.class)
public class ReactiveTfvcClientHolderTest extends IdeaAbstractTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final Disposable disposable = Disposer.newDisposable();

    @Mock
    private PropertyService propertyService;

    @Mock
    private MockedStatic<PropertyService> propertyServiceStatic;

    @Before
    public void setUp() {
        propertyServiceStatic.when(PropertyService::getInstance).thenReturn(propertyService);
        when(propertyService.getProperty(PropertyService.PROP_TF_SDK_EULA_ACCEPTED)).thenReturn("true");
    }

    @After
    public void tearDown() {
        Disposer.dispose(disposable);
    }

    @Test
    public void deadProcessIsReplaced() {
        ReactiveTfvcClientHost first = createHost();
        ReactiveTfvcClientHost second = createHost();
        ReactiveTfvcClientHolder holder = new ReactiveTfvcClientHolder();
        Disposer.register(disposable, holder);

        try (MockedStatic<ReactiveTfvcClientHost> hostStatic = Mockito.mockStatic(ReactiveTfvcClientHost.class)) {
            hostStatic.when(() -> ReactiveTfvcClientHost.create(any(), any())).thenReturn(first, second);

            assertSame(first, getClient(holder));
            assertSame("A running process is used again", first, getClient(holder));

            when(first.isAlive()).thenReturn(false);
            assertSame(second, getClient(holder));
        }
    }

    @Test
    public void hostKnowsThatItsProcessHasStopped() throws Exception {
        Assume.assumeTrue("The process is a shell script", SystemInfo.isUnix);
        Path bin = folder.newFolder("backend", "bin").toPath();
        Path script = Files.write(bin.resolve("backend"), "exit 3\n".getBytes());

        ReactiveTfvcClientHost host = ReactiveTfvcClientHost.create(disposable, script);

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (host.isAlive() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertFalse(host.isAlive());
    }

    private static ReactiveTfvcClientHost createHost() {
        ReactiveTfvcClientHost host = mock(ReactiveTfvcClientHost.class);
        when(host.startAsync()).thenReturn(CompletableFuture.completedFuture(null));
        when(host.isAlive()).thenReturn(true);
        return host;
    }

    private static ReactiveTfvcClientHost getClient(ReactiveTfvcClientHolder holder) {
        return holder.getClient(null).toCompletableFuture().join();
    }
}
