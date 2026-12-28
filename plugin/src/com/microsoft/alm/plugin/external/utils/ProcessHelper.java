// Copyright (c) Microsoft. All rights reserved.
// Licensed under the MIT license. See License.txt in the project root.

package com.microsoft.alm.plugin.external.utils;

import com.intellij.execution.configurations.GeneralCommandLine;
import org.apache.commons.lang.StringUtils;

import java.io.File;
import java.io.IOException;
import java.util.List;

public class ProcessHelper {
    /**
     * Since JDK 24, one XML document may contain at most 100,000 characters of entities, and every escaped character
     * counts. A server with many projects sends more than that, e.g. in the metadata of the work items. The names of the
     * properties are unknown to older versions of Java, which ignore them.
     */
    public static final String XML_LIMITS_JAVA_ARGS =
            "-Djdk.xml.maxGeneralEntitySizeLimit=0 -Djdk.xml.totalEntitySizeLimit=0";

    /**
     * Starts the TF command line client.
     *
     * @param workingDirectory directory to run the client in. By default, it's the directory of the client itself: the
     *                         client prints directories relative to the working one, and the output shouldn't depend on
     *                         how the IDE was started.
     * @param arguments        path to the client and its arguments.
     */
    public static Process startProcess(final String workingDirectory, final List<String> arguments) throws IOException {
        final ProcessBuilder pb = new ProcessBuilder(arguments);

        // Disable any telemetry that the tool may initiate
        pb.environment().put("TF_NOTELEMETRY", "TRUE");
        // The native-access/Unsafe flags silence JDK 24+ "restricted method" warnings that the TEE CLC (JNA,
        // sun.misc.Unsafe) triggers on stderr; the CLC always runs on the IDE's JBR because of the PATH patch below.
        // Since JDK 18, the standard streams have encodings of their own, and on Windows it's the ANSI code page.
        pb.environment().put("TF_ADDITIONAL_JAVA_ARGS",
                "-Duser.country=US -Duser.language=en"
                        + " -Dfile.encoding=utf-8 -Dstdout.encoding=utf-8 -Dstderr.encoding=utf-8"
                        + " " + XML_LIMITS_JAVA_ARGS
                        + " --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow");
        pb.environment().put("PATH", getPatchedPathWithCurrentJavaBinLocation());

        pb.directory(new File(getWorkingDirectory(workingDirectory, arguments.get(0))));
        return pb.start();
    }

    /**
     * Returns the directory in which {@link #startProcess} runs the client. The client prints some paths relative to it.
     *
     * @param workingDirectory requested directory, or an empty string for the default one
     * @param toolLocation     path to the client
     */
    public static String getWorkingDirectory(final String workingDirectory, final String toolLocation) {
        return StringUtils.isNotEmpty(workingDirectory)
                ? workingDirectory
                : new File(toolLocation).getAbsoluteFile().getParent();
    }

    /**
     * Adds current Java to the PATH environment variable for the passed command line.
     */
    public static GeneralCommandLine patchPathEnvironmentVariable(GeneralCommandLine commandLine) {
        return commandLine.withEnvironment("PATH", getPatchedPathWithCurrentJavaBinLocation());
    }

    private static String getPatchedPathWithCurrentJavaBinLocation() {
        String currentJavaHome = System.getProperty("java.home");
        String originPathVariable = System.getenv("PATH");
        return currentJavaHome + File.separator + "bin" + File.separator + File.pathSeparator + originPathVariable;
    }
}
