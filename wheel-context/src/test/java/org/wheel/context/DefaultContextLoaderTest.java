package org.wheel.context;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultContextLoaderTest {

    private static final String CONFIG = """
            <beans xmlns="http://www.springframework.org/schema/beans"
                   xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                   xsi:schemaLocation="http://www.springframework.org/schema/beans http://www.springframework.org/schema/beans/spring-beans.xsd">
                <bean id="marker" class="java.lang.Object"/>
            </beans>
            """;

    @TempDir
    Path work;

    private final DefaultContextLoader loader = new DefaultContextLoader();

    @BeforeEach
    void configure() {
        loader.setConfigLocations(new String[] {"classpath*:wheel-config/applicationContext*.xml"});
    }

    @Test
    void loadsJarWithConfig() throws Exception {
        ContextLoadImage image = load(jar("good.jar", "wheel-config/applicationContext-a.xml"));

        assertTrue(image.isSuccess());
        assertTrue(image.getApplicationContext().containsBean("marker"));
    }

    @Test
    void failsWhenJarIsCorrupt() throws Exception {
        assertFailure(load(corruptJar()), "broken.jar");
    }

    @Test
    void failsWhenOneOfSeveralJarsIsCorrupt() throws Exception {
        assertFailure(load(jar("good.jar", "wheel-config/applicationContext-a.xml"), corruptJar()), "broken.jar");
    }

    @Test
    void failsWhenNoJarContainsConfig() throws Exception {
        assertFailure(load(jar("noconfig.jar", "other/file.xml")), "wheel-config/applicationContext*.xml");
    }

    @Test
    void acceptsLibraryJarNextToJarWithConfig() throws Exception {
        assertTrue(load(jar("lib.jar", "other/file.xml"), jar("good.jar", "wheel-config/applicationContext-a.xml")).isSuccess());
    }

    @Test
    void startsEmptyWhenThereAreNoJarsYet() {
        assertTrue(load().isSuccess());
    }

    private static void assertFailure(ContextLoadImage image, String expectedInMessage) {
        assertFalse(image.isSuccess());
        assertTrue(image.getFailure().getMessage().contains(expectedInMessage), image.getFailure().getMessage());
    }

    private ContextLoadImage load(Path... jars) {
        return loader.load("test", Arrays.stream(jars).map(Path::toFile).toArray(File[]::new), new HashMap<>());
    }

    /** The first half of a valid jar, as seen while an upload is still in progress. */
    private Path corruptJar() throws IOException {
        byte[] complete = Files.readAllBytes(jar("complete.jar", "wheel-config/applicationContext-b.xml"));
        return Files.write(work.resolve("broken.jar"), Arrays.copyOf(complete, complete.length / 2));
    }

    private Path jar(String name, String entry) throws IOException {
        Path jar = work.resolve(name);
        try(JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new JarEntry(entry.substring(0, entry.lastIndexOf('/') + 1)));
            out.closeEntry();
            out.putNextEntry(new JarEntry(entry));
            out.write(CONFIG.getBytes());
            out.closeEntry();
        }
        return jar;
    }
}
