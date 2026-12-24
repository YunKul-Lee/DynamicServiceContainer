package org.wheel.web.servlet;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the servlet in an embedded Tomcat and deploys controller jars that are compiled on the fly,
 * so the controllers are only reachable through the hot deploy class loader.
 */
class WheelDispatcherServletTest {

    private static final String CONTROLLER = """
            package hot;

            import org.springframework.stereotype.Controller;
            import org.springframework.web.bind.annotation.*;

            @Controller
            public class HotController {

                @GetMapping("/version")
                @ResponseBody
                public String version() { return "%1$s"; }

                @GetMapping("/items/{id}")
                @ResponseBody
                public String item(@PathVariable("id") String id) { return "item " + id; }

                @GetMapping("/fail")
                public void fail() { throw new IllegalStateException("boom"); }

                @ExceptionHandler(IllegalStateException.class)
                @ResponseStatus(org.springframework.http.HttpStatus.CONFLICT)
                @ResponseBody
                public String handle(IllegalStateException ex) { return "handled " + ex.getMessage(); }
            }
            """;

    private static final String CONFIG = """
            <beans xmlns="http://www.springframework.org/schema/beans"
                   xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                   xmlns:mvc="http://www.springframework.org/schema/mvc"
                   xsi:schemaLocation="http://www.springframework.org/schema/beans http://www.springframework.org/schema/beans/spring-beans.xsd
                                       http://www.springframework.org/schema/mvc http://www.springframework.org/schema/mvc/spring-mvc.xsd">
                <mvc:annotation-driven/>
                <bean class="%s"/>
            </beans>
            """;

    @TempDir
    Path work;

    private final HttpClient client = HttpClient.newHttpClient();
    private Path deployDir;
    private Tomcat tomcat;

    @BeforeEach
    void start() throws Exception {
        deployDir = Files.createDirectory(work.resolve("deploy"));
        System.setProperty("wheel.srcJarDirectory", deployDir.toString());
        System.setProperty("wheel.destJarBaseDirectory", work.resolve("loads").toString());
        deploy("V1", "hot.HotController");

        tomcat = new Tomcat();
        tomcat.setBaseDir(work.resolve("tomcat").toString());
        tomcat.setPort(0);
        Context context = tomcat.addContext("", new File("src/test/webapp").getAbsolutePath());
        context.setParentClassLoader(getClass().getClassLoader());
        Tomcat.addServlet(context, "dispatcher", new WheelDispatcherServlet()).setLoadOnStartup(1);
        context.addServletMappingDecoded("/", "dispatcher");
        tomcat.getConnector();
        tomcat.start();
    }

    @AfterEach
    void stop() throws Exception {
        tomcat.stop();
        tomcat.destroy();
        System.clearProperty("wheel.srcJarDirectory");
        System.clearProperty("wheel.destJarBaseDirectory");
    }

    @Test
    void servesControllerFromDeployedJar() throws Exception {
        assertResponse(200, "V1", get("/version"));
        assertResponse(200, "item 42", get("/items/42"));
    }

    @Test
    void replacingJarSwitchesVersionWithoutRestart() throws Exception {
        assertResponse(200, "V1", get("/version"));

        deploy("V2", "hot.HotController");

        awaitVersion("V2");
    }

    @Test
    void brokenJarKeepsCurrentVersionUntilFixedJarArrives() throws Exception {
        deploy("BROKEN", "hot.DoesNotExist");
        Thread.sleep(3000);
        assertResponse(200, "V1", get("/version"));

        deploy("V3", "hot.HotController");
        awaitVersion("V3");
    }

    @Test
    void corruptJarKeepsCurrentVersionUntilFixedJarArrives() throws Exception {
        Files.writeString(deployDir.resolve("hot.jar"), "not a jar");
        Thread.sleep(3000);
        assertResponse(200, "V1", get("/version"));

        deploy("V4", "hot.HotController");
        awaitVersion("V4");
    }

    @Test
    void exceptionHandlerResultIsReturnedToClient() throws Exception {
        assertResponse(409, "handled boom", get("/fail"));
    }

    @Test
    void stoppingApplicationStopsMonitorThread() throws Exception {
        assertEquals(1, liveMonitorThreads());

        tomcat.stop();

        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while(liveMonitorThreads() > 0 && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertEquals(0, liveMonitorThreads());
    }

    private static long liveMonitorThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().startsWith("DefaultMultiVersionContextContainer.MonitoringThread"))
                .count();
    }

    @Test
    void unknownPathIsNotFound() throws Exception {
        assertEquals(404, get("/nope").statusCode());
    }

    @Test
    void unsupportedMethodIsRejectedWithAllowHeader() throws Exception {
        HttpResponse<String> response = client.send(
                request("/version").POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(405, response.statusCode());
        assertTrue(response.headers().firstValue("Allow").orElse("").contains("GET"));
    }

    private void awaitVersion(String expected) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while(!expected.equals(get("/version").body()) && System.nanoTime() < deadline) {
            Thread.sleep(200);
        }
        assertResponse(200, expected, get("/version"));
    }

    private static void assertResponse(int status, String body, HttpResponse<String> response) {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(body, response.body());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + tomcat.getConnector().getLocalPort() + path));
    }

    /** Compiles the controller and moves the finished jar into the watched directory in one step. */
    private void deploy(String version, String beanClass) throws IOException {
        Path build = Files.createTempDirectory(work, "build");
        Path source = build.resolve("HotController.java");
        Files.writeString(source, CONTROLLER.formatted(version));

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        int result = compiler.run(null, null, null,
                "-classpath", System.getProperty("java.class.path"), "-d", build.toString(), source.toString());
        assertEquals(0, result, "controller must compile");

        Path jar = build.resolve("hot.jar");
        try(JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            // Spring needs the directory entry to resolve the wildcard config location.
            out.putNextEntry(new JarEntry("wheel-config/"));
            out.closeEntry();
            out.putNextEntry(new JarEntry("hot/HotController.class"));
            Files.copy(build.resolve("hot/HotController.class"), out);
            out.closeEntry();
            out.putNextEntry(new JarEntry("wheel-config/applicationContext-hot.xml"));
            out.write(CONFIG.formatted(beanClass).getBytes());
            out.closeEntry();
        }
        Files.move(jar, deployDir.resolve("hot.jar"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
