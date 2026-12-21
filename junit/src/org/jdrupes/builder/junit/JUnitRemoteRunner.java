/*
 * JDrupes Builder
 * Copyright (C) 2025 Michael N. Lipp
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.jdrupes.builder.junit;

import com.google.common.flogger.FluentLogger;
import static com.google.common.flogger.LazyArgs.*;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jdrupes.builder.api.BuildException;
import org.jdrupes.builder.api.ConfigurationException;
import org.jdrupes.builder.api.Generator;
import static org.jdrupes.builder.api.Intent.*;
import org.jdrupes.builder.api.MergedTestProject;
import org.jdrupes.builder.api.Project;
import org.jdrupes.builder.api.Resource;
import org.jdrupes.builder.api.ResourceRequest;
import static org.jdrupes.builder.api.ResourceType.*;
import org.jdrupes.builder.api.Resources;
import org.jdrupes.builder.api.TestResult;
import org.jdrupes.builder.core.AbstractGenerator;
import org.jdrupes.builder.java.ClassTree;
import org.jdrupes.builder.java.CodeContribution;
import static org.jdrupes.builder.java.JavaTypes.*;

/// A [Generator] for [TestResult]s that runs the tests in a separate
/// JVM. This is more expensive than [JUnitTestRunner], but it provides
/// a high degree of isolation: the class path of the forked JVM consists
/// of the test class path and the JDK only - the builder's bundled
/// classes are not on it, so they cannot shadow the versions declared
/// by the project under test. Use this runner for tests that are
/// sensitive to the class path, e.g. tests that launch a build
/// themselves.
///
/// The test class path is built as described in [JUnitTestRunner]. The
/// forked JVM is started with the single file source launcher of the
/// java command, using the {@code RemoteRunnerMain} source, which is a
/// resource of this module. The runner writes a summary of the test
/// results to a file, from which the [TestResult] is created.
///
/// A test engine and the JUnit platform launcher must be provided to
/// the runner's project as dependencies, e.g. as:
/// ```
/// project.dependency(Consume, new MvnRepoLookup()
///     .bom("org.junit:junit-bom:5.14.2")
///     .resolve("org.junit.jupiter:junit-jupiter-api")
///     .resolve(Scope.Runtime,
///        "org.junit.jupiter:junit-jupiter-engine")
///     .resolve("org.junit.platform:junit-platform-launcher"));
/// ```
///
public class JUnitRemoteRunner extends AbstractGenerator {

    private static final FluentLogger logger = FluentLogger.forEnclosingClass();
    private static final String RUNNER_RESOURCE = "RemoteRunnerMain.java.txt";
    private static final String RUNNER_SOURCE_FILE = "RemoteRunnerMain.java";
    private boolean ignoreFailed;
    private Object syncObject;
    private Duration timeout;
    private Path workingDirectory;

    /// Initializes a new remote test runner.
    ///
    /// @param project the project
    ///
    public JUnitRemoteRunner(Project project) {
        super(project);
        this.workingDirectory = project.directory();
    }

    /// Ignore failed tests. If invoked, the test runner does not set the
    /// faulty flag of the test results if a test has failed.
    ///
    /// @return the remote test runner
    ///
    public JUnitRemoteRunner ignoreFailed() {
        this.ignoreFailed = true;
        return this;
    }

    /// By default, [JUnitRemoteRunner]s run independently of each other.
    ///
    /// By invoking this method, [JUnitRemoteRunner]s with the same
    /// [syncObject] are synchronized, i.e. run in sequence.
    ///
    /// @param syncObject the sync object
    /// @return the remote test runner
    ///
    public JUnitRemoteRunner syncOn(Object syncObject) {
        this.syncObject = syncObject;
        return this;
    }

    /// Set a timeout for the test run. If the forked JVM does not
    /// terminate within the timeout, it is destroyed forcibly and a
    /// [BuildException] is thrown. If not invoked, the runner waits
    /// indefinitely.
    ///
    /// @param timeout the timeout
    /// @return the remote test runner
    ///
    public JUnitRemoteRunner timeout(Duration timeout) {
        this.timeout = timeout;
        return this;
    }

    /// Set the working directory for the forked JVM. If not invoked, the
    /// project's directory is used as the working directory. Setting the
    /// working directory is relevant when the tests write files with
    /// relative paths, e.g. the logging file handler of the build launched
    /// by the tests.
    ///
    /// @param workingDirectory the working directory
    /// @return the remote test runner
    ///
    public JUnitRemoteRunner workingDirectory(Path workingDirectory) {
        this.workingDirectory = workingDirectory;
        return this;
    }

    @Override
    protected <T extends Resource> Collection<T>
            doProvide(ResourceRequest<T> requested) {
        // Check if provided and evaluate for most special type
        if (!requested.accepts(TestResultType)) {
            return Collections.emptyList();
        }
        if (!requested.isFor(TestResultType)) {
            @SuppressWarnings("unchecked")
            var result = (Collection<T>) resources(of(TestResultType)).toList();
            return result;
        }

        // Collect the classpath.
        var cpResources = Resources.of(CodeContributionsType)
            .addAll(project().resources(of(CodeContributionType)
                .using(Consume, Reveal, Expose, Supply)));
        if (project() instanceof MergedTestProject) {
            cpResources.addAll(project().parentProject().get()
                .resources(of(CodeContributionType).using(Consume,
                    Reveal, Expose, Supply)));
        }
        var classPath = Stream
            .concat(project()
                .resources(of(CodeContributionType).using(Consume, Reveal)),
                cpResources.stream())
            .map(CodeContribution::toPath).map(Path::toString)
            .collect(Collectors.joining(File.pathSeparator));
        logger.atFiner().log("Running tests in %s remotely with classpath %s",
            project(), lazy(() -> classPath));

        // Discover all tests from generator's output
        var testClassTrees = project().providers(Consume, Reveal).filter(
            p -> p instanceof Generator).resources(of(ClassTreeType))
            .map(ClassTree::root).collect(Collectors.toSet());

        // Run the tests
        var summary = syncObject != null
            ? runSynchronized(classPath, testClassTrees)
            : runRemote(classPath, testClassTrees);

        // Evaluate results
        var result = TestResult.of(project(), this,
            buildName(summary.names()), summary.started(), summary.failed());
        if ((summary.failed() > 0 || summary.containersFailed() > 0)
            && !ignoreFailed) {
            result.setFaulty();
        }
        @SuppressWarnings("unchecked")
        var asList = List.of((T) result);
        return asList;
    }

    @SuppressWarnings("PMD.AvoidSynchronizedStatement")
    private RemoteSummary runSynchronized(String classPath,
            Set<Path> testClassTrees) {
        synchronized (syncObject) {
            return runRemote(classPath, testClassTrees);
        }
    }

    @SuppressWarnings("PMD.AvoidLiteralsInIfCondition")
    private RemoteSummary runRemote(String classPath,
            Set<Path> testClassTrees) {
        try {
            var tempDir = Files.createTempDirectory("junit-remote-runner");
            try {
                var runnerSource = tempDir.resolve(RUNNER_SOURCE_FILE);
                Files.writeString(runnerSource, readRunnerSource(),
                    StandardCharsets.UTF_8);
                var resultsFile = tempDir.resolve("results.txt");
                var command = new ArrayList<String>();
                command.add(Path.of(System.getProperty("java.home"), "bin",
                    "java").toString());
                command.add("--enable-native-access=ALL-UNNAMED");
                command.add("-Duser.language=en_US");
                command.add("-cp");
                command.add(classPath);
                command.add(runnerSource.toString());
                command.add(resultsFile.toString());
                command.add(project().name());
                testClassTrees.stream().map(Path::toString)
                    .forEach(command::add);
                logger.atInfo().log("Running tests in project %s in a"
                    + " remote JVM", project().name());
                var processBuilder = new ProcessBuilder(command)
                    .inheritIO();
                if (workingDirectory != null) {
                    processBuilder.directory(workingDirectory.toFile());
                }
                var process = processBuilder.start();
                if (!waitFor(process)) {
                    throw new BuildException().from(project()).message(
                        timeout == null ? "Tests did not terminate"
                            : "Tests did not terminate within %s",
                        timeout);
                }
                if (process.exitValue() == 2) {
                    throw new BuildException().from(project()).message(
                        "The test runner failed to execute the tests");
                }
                return parseResults(resultsFile);
            } finally {
                deleteRecursively(tempDir);
            }
        } catch (IOException e) {
            throw new BuildException().from(project()).cause(e);
        }
    }

    private boolean waitFor(Process process) {
        try {
            if (timeout == null) {
                process.waitFor();
            } else if (process.waitFor(timeout.toMillis(),
                TimeUnit.MILLISECONDS)) {
                return true;
            } else {
                process.destroyForcibly();
                return false;
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            return false;
        }
    }

    @SuppressWarnings("PMD.AvoidLiteralsInIfCondition")
    private RemoteSummary parseResults(Path resultsFile) throws IOException {
        long started = 0;
        long failed = 0;
        long containersFailed = 0;
        var names = new ArrayList<String>();
        for (var line : Files.readAllLines(resultsFile,
            StandardCharsets.UTF_8)) {
            var parts = line.split(" ", 2);
            if (parts.length != 2) {
                continue;
            }
            switch (parts[0]) {
            case "started" -> started = Long.parseLong(parts[1]);
            case "failed" -> failed = Long.parseLong(parts[1]);
            case "containers-failed" -> containersFailed
                = Long.parseLong(parts[1]);
            case "test" -> names.add(parts[1]);
            default -> {
                // ignore
            }
            }
        }
        return new RemoteSummary(started, failed, containersFailed, names);
    }

    @SuppressWarnings("PMD.ShortVariable")
    private static String readRunnerSource() {
        try (var in = JUnitRemoteRunner.class.getResourceAsStream(
            RUNNER_RESOURCE)) {
            if (in == null) {
                throw new ConfigurationException().message(
                    "Runner resource %s not found", RUNNER_RESOURCE);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("PMD.AvoidLiteralsInIfCondition")
    private String buildName(List<String> names) {
        StringBuilder asList = new StringBuilder();
        for (var name : names) {
            if (!asList.isEmpty()) {
                asList.append(", ");
            }
            if (asList.length() > 30) {
                asList.append(" ...");
                break;
            }
            asList.append(name);
        }
        return asList.toString();
    }

    private static void deleteRecursively(Path directory) {
        try (var walk = Files.walk(directory)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) { // NOPMD
                    // ignore
                }
            });
        } catch (IOException e) { // NOPMD
            // ignore
        }
    }

    /// The summary of a remote test run.
    ///
    /// @param started the number of started tests
    /// @param failed the number of failed tests
    /// @param containersFailed the number of failed test classes
    /// @param names the display names of the test classes
    ///
    private record RemoteSummary(long started, long failed,
            long containersFailed,
            List<String> names) {
    }
}
