package basic;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jdrupes.builder.api.Launcher;
import org.jdrupes.builder.api.Project;
import static org.jdrupes.builder.api.ResourceType.*;
import org.jdrupes.builder.java.JarFile;
import static org.jdrupes.builder.java.JavaTypes.*;
import org.jdrupes.builder.startup.TestLauncher;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class BuildTest {
    private static Launcher launcher;

    @BeforeAll
    public static void initProject() throws URISyntaxException {
        var buildRoot = Path.of(BuildTest.class.getProtectionDomain()
            .getCodeSource().getLocation().toURI())
            .getParent().getParent().getParent();
        launcher = new TestLauncher(
            Thread.currentThread().getContextClassLoader(), buildRoot,
            new String[0]);
        launcher.resources(launcher.rootProject().projects("**"),
            launcher.rootProject().of(CleanlinessType).usingAll());
    }

    @AfterAll
    public static void cleanUp() throws Exception {
        launcher.close();
    }

    @Test
    public void testLibraries() throws IOException {
        var jars = launcher.resources(Stream.of(launcher.rootProject()),
            launcher.rootProject().of(JarFileType).usingAll())
            .collect(Collectors.toSet());
        var paths = jars.stream().map(JarFile::path).toList();
        assertEquals(1, paths.stream().filter(
            p -> p.toString().endsWith("base1/build/libs/base1-0.0.0.jar"))
            .count());
        assertEquals(1, paths.stream().filter(
            p -> p.toString().endsWith("base2/build/libs/base2-0.0.0.jar"))
            .count());
        assertEquals(1, paths.stream().filter(
            p -> p.toString().endsWith("app/build/libs/app-0.0.0.jar"))
            .count());
        assertEquals(1, paths.stream().filter(
            p -> p.toString().endsWith("app/build/app/app-0.0.0.jar"))
            .count());
        var appJarPath = paths.stream()
            .filter(p -> p.toString().endsWith("app/build/app/app-0.0.0.jar"))
            .findFirst().get();
        try (var jarFile = new java.util.jar.JarFile(appJarPath.toFile())) {
            var entryNames = Collections.list(jarFile.entries()).stream()
                .map(e -> e.getName()).toList();
            List.of("META-INF/MANIFEST.MF", "builder/test/base1/Base1.class",
                "builder/test/base1/test.properties",
                "builder/test/app/App.class", "builder/test/base2/Base2.class")
                .stream().forEach(e -> assertTrue(entryNames.contains(e)));
        }
    }

    @Test
    public void testCopied() throws IOException {
        var prjs = launcher.rootProject().projects("base1")
            .collect(Collectors.toSet());
        assertEquals(1, prjs.size());
        Project base1 = prjs.iterator().next();
        var resTrees = launcher.resources(Stream.of(base1),
            base1.of(JavaResourceTreeType).usingAll())
            .collect(Collectors.toSet());
        var copiedTree = resTrees.stream()
            .filter(t -> t.root().toString().contains("copied")).findFirst();
        assertTrue(copiedTree.isPresent());
        assertTrue(copiedTree.get().paths().filter(p -> p.toString()
            .contains("test-copy.properties")).findFirst().isPresent());
    }

    @Test
    public void testScript() throws IOException {
        var prjs = launcher.rootProject().projects("base1")
            .collect(Collectors.toSet());
        assertEquals(1, prjs.size());
        Project base1 = prjs.iterator().next();
        var resTrees = launcher.resources(Stream.of(base1),
            base1.of(JavaResourceTreeType).usingAll())
            .collect(Collectors.toSet());
        var scriptTree = resTrees.stream().filter(t -> t.root().toString()
            .contains("fromScript")).findFirst();
        assertTrue(scriptTree.isPresent());
        assertTrue(scriptTree.get().paths().filter(p -> p.toString()
            .contains("more.properties")).findFirst().isPresent());
    }
}