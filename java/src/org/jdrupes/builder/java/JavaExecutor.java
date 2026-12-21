/*
 * JDrupes Builder
 * Copyright (C) 2026 Michael N. Lipp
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

package org.jdrupes.builder.java;

import com.google.common.flogger.FluentLogger;
import static com.google.common.flogger.LazyArgs.*;
import io.vavr.control.Option;
import io.vavr.control.Try;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jdrupes.builder.api.BuildException;
import org.jdrupes.builder.api.ConfigurationException;
import org.jdrupes.builder.api.ExecResult;
import org.jdrupes.builder.api.FileResource;
import org.jdrupes.builder.api.FileTree;
import org.jdrupes.builder.api.Project;
import org.jdrupes.builder.api.Renamable;
import org.jdrupes.builder.api.RequiredResourceSupport;
import org.jdrupes.builder.api.Resource;
import org.jdrupes.builder.api.ResourceProvider;
import org.jdrupes.builder.api.ResourceRequest;
import org.jdrupes.builder.api.ResourceRetriever;
import org.jdrupes.builder.api.ResourceType;
import static org.jdrupes.builder.api.ResourceType.*;
import org.jdrupes.builder.api.Resources;
import org.jdrupes.builder.core.AbstractProvider;
import org.jdrupes.builder.core.StreamCollector;
import static org.jdrupes.builder.java.JavaTypes.*;

/// A provider for [execution results][ExecResult]s from invoking a JVM.
///
/// The working directory is the project directory.
///
/// Additional arguments for the executed JVM can be specified with
/// [#vmArgs]. They are placed before the main class or module
/// specification.
///
/// If the property {@code javaExecutor.debug} is set to a port number
/// (e.g. by specifying {@code -PjavaExecutor.debug=8000} when
/// starting jdbld), the executed JVM is started in debug mode,
/// waiting for a debugger connection on the given port. It is
/// started with the argument
///
/// ```
/// -agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=*:<port>
/// ```
///
/// so that it suspends until a debugger attaches. To avoid
/// ambiguities, starting a JVM in this mode is globally synchronized:
/// only one such JVM runs at a time. While the JVM waits for the
/// connection, a message identifying the project and the provider is
/// printed on the standard error stream.
///
/// ## JPMS support
///
/// When [module] is set, execution uses `--module` instead of `-cp`.
/// Modular classpath elements are placed on the `--module-path` and
/// the main class is specified as `module/class`. Non-modular elements
/// remain on the classpath (`-cp`).
///
@SuppressWarnings("PMD.TooManyMethods")
public class JavaExecutor extends AbstractProvider
        implements ResourceRetriever, Renamable, RequiredResourceSupport {

    /// The key of the property that specifies the port on which the
    /// executed JVM waits for a debugger connection.
    public static final String DEBUG_PROPERTY = "javaExecutor.debug";
    private static final FluentLogger logger = FluentLogger.forEnclosingClass();
    private static final Object DEBUG_LOCK = new Object();
    private final Project project;
    private final StreamCollector<Resource> requiredResources
        = new StreamCollector<>(false);
    private final StreamCollector<ResourceProvider> providers
        = StreamCollector.cached();
    private String mainClass;
    private String module;
    private final List<String> arguments = new ArrayList<>();
    private final List<String> vmArguments = new ArrayList<>();

    /// Initializes a new java executor.
    ///
    /// @param project the project
    ///
    public JavaExecutor(Project project) {
        this.project = project;
        rename(JavaExecutor.class.getSimpleName() + " in " + project);
    }

    @Override
    public JavaExecutor name(String name) {
        rename(name);
        return this;
    }

    @Override
    public JavaExecutor required(Stream<? extends Resource> resources) {
        requiredResources.add(resources);
        return this;
    }

    @Override
    public JavaExecutor required(Path root, String pattern) {
        requiredResources
            .add(Stream.of(FileTree.of(project, root, pattern)));
        return this;
    }

    @Override
    public JavaExecutor required(Path root) {
        requiredResources.add(
            Stream.of(FileResource.of(project.directory().resolve(root))));
        return this;
    }

    /// Additionally uses the given providers for obtaining required resources.
    ///
    /// @param providers the providers
    /// @return the java executor
    ///
    @Override
    public JavaExecutor addFrom(ResourceProvider... providers) {
        addFrom(Stream.of(providers));
        return this;
    }

    /// Additionally uses the given providers for obtaining required resources.
    ///
    /// @param providers the providers
    /// @return the java executor
    ///
    @Override
    public JavaExecutor addFrom(Stream<ResourceProvider> providers) {
        this.providers.add(providers.filter(p -> !p.equals(this)));
        return this;
    }

    /// Returns the main class.
    ///
    /// @return the main class
    ///
    public String mainClass() {
        return mainClass;
    }

    /// Sets the main class.
    ///
    /// @param mainClass the new main class
    /// @return the jar generator for method chaining
    ///
    public JavaExecutor mainClass(String mainClass) {
        this.mainClass = Objects.requireNonNull(mainClass);
        return this;
    }

    /// Returns the module name for module-path execution.
    ///
    /// @return the module name
    ///
    public String module() {
        return module;
    }

    /// Sets the module name for module-path execution. When set, the
    /// executor uses `--module module/class` instead of `-cp ... class`.
    /// Modular code contributions are placed on `--module-path`.
    ///
    /// @param module the module name
    /// @return this executor
    ///
    public JavaExecutor module(String module) {
        this.module = Objects.requireNonNull(module);
        return this;
    }

    /// Add the given arguments.
    ///
    /// @param args the arguments
    /// @return the java executor
    ///
    public JavaExecutor args(String... args) {
        arguments.addAll(Arrays.asList(args));
        return this;
    }

    /// Add arguments to be passed to the JVM in addition to the
    /// arguments this executor passes by default. The arguments are
    /// placed before the main class or module specification.
    ///
    /// @param arguments the VM arguments
    /// @return the java executor
    ///
    public JavaExecutor vmArgs(String... arguments) {
        Collections.addAll(vmArguments, arguments);
        return this;
    }

    @Override
    protected <T extends Resource> Collection<T>
            doProvide(ResourceRequest<T> requested) {
        // Check if provided and evaluate for most special type
        if (!requested.accepts(ExecResultType)
            || requested.name().map(n -> !n.equals(name())).orElse(false)) {
            return Collections.emptyList();
        }
        if (!requested.isFor(ExecResultType)) {
            @SuppressWarnings({ "unchecked" })
            var result = (Collection<T>) resources(of(ExecResultType)
                .withName(name())).toList();
            return result;
        }

        // Make sure that the required resources are retrieved and exist
        var required = Resources.of(new ResourceType<Resources<Resource>>() {});
        required.addAll(requiredResources.stream());

        // Collect the classpath and check mainClass.
        var cpResources = Resources.of(CodeContributionsType)
            .addAll(providers.stream()
                .map(p -> p.resources(of(CodeContributionType).usingAll()))
                // Terminate to trigger all future stream evaluations before
                // starting to process the results.
                .toList().stream().flatMap(s -> s));

        if (mainClass == null) {
            findMainClass(cpResources);
        }
        if (mainClass == null) {
            throw new ConfigurationException().from(this).message(
                "No main class defined for %s", name());
        }

        // Build command
        List<String> command;
        if (module != null) {
            command = buildModuleCommand(cpResources);
        } else {
            command = buildClasspathCommand(cpResources);
        }
        var debugPort = context().property(DEBUG_PROPERTY, null);
        Integer debug = debugPort == null ? null : parsePort(debugPort);
        command.addAll(1, vmArguments);
        if (debug != null) {
            command.add(1, "-agentlib:jdwp=transport=dt_socket,server=y,"
                + "suspend=y,address=*:" + debug);
        }
        logger.atInfo().log("Executing %s",
            command.stream().collect(Collectors.joining(" ")));

        try {
            var execResult = debug != null
                ? executeDebug(command, debug)
                : executeCommand(command);
            if (execResult.exitValue() != 0) {
                execResult.setFaulty();
            }
            @SuppressWarnings("unchecked")
            var result = (Collection<T>) List.of(execResult);
            return result;
        } catch (IOException | InterruptedException e) {
            throw new BuildException().from(this).cause(e);
        }
    }

    @SuppressWarnings({ "PMD.AvoidSynchronizedStatement",
        "PMD.SystemPrintln" })
    private ExecResult<?> executeDebug(List<String> command, int port)
            throws IOException, InterruptedException {
        synchronized (DEBUG_LOCK) {
            System.err.printf("Waiting for debugger connection"
                + " on port %d for project %s, provider %s%n",
                port, project.name(), this);
            return executeCommand(command);
        }
    }

    private ExecResult<?> executeCommand(List<String> command)
            throws IOException, InterruptedException {
        ProcessBuilder processBuilder = new ProcessBuilder(command)
            .directory(project.directory().toFile())
            .redirectInput(Redirect.INHERIT);
        Process process = processBuilder.start();
        copyData(process.getInputStream(), context().out());
        copyData(process.getErrorStream(), context().error());
        return ExecResult.of(this, mainClass, process.waitFor());
    }

    private static int parsePort(String value) {
        int port;
        try {
            port = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            port = -1;
        }
        if (port < 1 || port > 65_535) {
            throw new ConfigurationException().message(
                "Invalid port for property %s: %s", DEBUG_PROPERTY, value);
        }
        return port;
    }

    /// Builds a classpath-based java command.
    ///
    /// @param cpResources the classpath resources
    /// @return the command list
    ///
    private List<String> buildClasspathCommand(
            Resources<CodeContribution> cpResources) {
        var classpath = cpResources.stream().map(e -> e.toPath().toString())
            .collect(Collectors.joining(File.pathSeparator));
        logger.atFiner().log("Executing with classpath %s",
            lazy(() -> classpath));
        List<String> command = new ArrayList<>(List.of(
            System.getProperty("java.home") + "/bin/java",
            "-cp", classpath,
            mainClass));
        command.addAll(arguments);
        return command;
    }

    /// Builds a module-path java command with `--module module/class`.
    ///
    /// @param codeContributions the code contributions
    /// @return the command list
    ///
    private List<String> buildModuleCommand(
            Resources<CodeContribution> codeContributions) {
        var moduleElements = codeContributions.stream()
            .filter(cc -> cc.isModular()).toList();
        var classpathElements = codeContributions.stream()
            .filter(cc -> !cc.isModular()).toList();

        List<String> command = new ArrayList<>(List.of(
            System.getProperty("java.home") + "/bin/java"));

        // Module-path
        if (!moduleElements.isEmpty()) {
            var modulePath = moduleElements.stream()
                .map(e -> e.toPath().toString())
                .collect(Collectors.joining(File.pathSeparator));
            command.add("--module-path");
            command.add(modulePath);
            logger.atFiner().log("Executing with module-path %s",
                lazy(() -> modulePath));
        }

        // Classpath for non-modular elements
        if (!classpathElements.isEmpty()) {
            var classpath = classpathElements.stream()
                .map(e -> e.toPath().toString())
                .collect(Collectors.joining(File.pathSeparator));
            command.add("-cp");
            command.add(classpath);
            logger.atFiner().log("Executing with classpath %s",
                lazy(() -> classpath));
        }

        // --module module/class
        command.add("--module");
        command.add(module + "/" + mainClass);
        command.addAll(arguments);
        return command;
    }

    private void findMainClass(Resources<CodeContribution> cpResources) {
        vavrStream(cpResources).filter(cpe -> cpe instanceof JarFile)
            .map(JarFile.class::cast).map(cpe -> Try.withResources(
                () -> new java.util.jar.JarFile(cpe.path().toFile()))
                .of(jar -> Try.of(jar::getManifest).toOption()
                    .flatMap(Option::of).map(Manifest::getMainAttributes)
                    .flatMap(a -> Option
                        .of(a.getValue(Attributes.Name.MAIN_CLASS))))
                .onFailure(e -> logger.atWarning().withCause(e).log(
                    "Problem reading %s", cpe))
                .toOption().flatMap(s -> s))
            .flatMap(Option::toStream).headOption().peek(mc -> mainClass = mc);
    }

    private void copyData(InputStream source, OutputStream sink) {
        Thread.startVirtualThread(() -> {
            try (source) {
                source.transferTo(sink);
            } catch (IOException e) { // NOPMD
            }
        });
    }

    /// To string.
    ///
    /// @return the string
    ///
    @Override
    public String toString() {
        return super.toString() + "[" + project.name() + "]";
    }
}
