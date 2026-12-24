package org.wheel.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.support.StaticApplicationContext;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JarDirChangeMonitorTest {

    @TempDir
    Path work;

    private final StubLoader loader = new StubLoader();
    private final DefaultMultiVersionContextContainer container = new DefaultMultiVersionContextContainer();
    private Path deployDir;

    @BeforeEach
    void start() throws Exception {
        deployDir = Files.createDirectory(work.resolve("deploy"));
        Files.writeString(deployDir.resolve("a.jar"), "a");

        container.setLoader(loader);
        container.setSrcJarDirectory(deployDir.toFile());
        container.setDestJarBaseDirectory(work.resolve("loads").toFile());
        container.setMonitorIntervalSecs(1);
        container.setFileCopyRetryIntervalMilis(30_000);
        container.afterPropertiesSet();
        container.startLoad().get();
        assertEquals(1, loader.loadCount.get());
    }

    @AfterEach
    void stop() throws Exception {
        container.destroy();
    }

    @Test
    void resumesReloadingAfterDirectoryDisappearsAndReturns() throws Exception {
        Path away = work.resolve("away");
        Files.move(deployDir, away);
        Thread.sleep(2500);
        Files.writeString(away.resolve("b.jar"), "b");
        Files.move(away, deployDir);

        assertTrue(await(() -> loader.loadCount.get() == 2), "jar change must be picked up after the directory is back");
    }

    @Test
    void emptiedDirectoryKeepsCurrentVersionUntilJarArrives() throws Exception {
        ContextLoadImage active = container.current();
        Files.delete(deployDir.resolve("a.jar"));
        Thread.sleep(2500);
        assertEquals(1, loader.loadCount.get());
        assertSame(active, container.current());

        Files.writeString(deployDir.resolve("b.jar"), "b");
        assertTrue(await(() -> loader.loadCount.get() == 2), "new jar must be picked up");
    }

    @Test
    void destroyStopsMonitorEvenWhileWaitingToRetryCopy() throws Exception {
        // A directory named *.jar can't be copied, so the monitor ends up sleeping between copy attempts.
        Files.createDirectory(deployDir.resolve("broken.jar"));
        assertTrue(await(() -> monitorIsIn("copyFileSafely")), "monitor must be waiting to retry");

        container.destroy();

        assertTrue(await(() -> !monitorIsIn("run")), "monitor must stop");
    }

    private static boolean monitorIsIn(String method) {
        return Thread.getAllStackTraces().entrySet().stream()
                .filter(e -> e.getKey().getName().startsWith("DefaultMultiVersionContextContainer.MonitoringThread"))
                .flatMap(e -> java.util.Arrays.stream(e.getValue()))
                .anyMatch(frame -> frame.getMethodName().equals(method));
    }

    private static boolean await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while(!condition.getAsBoolean()) {
            if(System.nanoTime() > deadline) {
                return false;
            }
            Thread.sleep(50);
        }
        return true;
    }

    private static class StubLoader implements ContextLoader {

        private final AtomicInteger loadCount = new AtomicInteger();
        private ContextLoaderListener listener;

        @Override
        public void registerListener(ContextLoaderListener listener) {
            this.listener = listener;
        }

        @Override
        public ContextLoadImage load(String loadId, File[] jarFiles, Map<String, Object> loadAttributes) {
            ContextLoadImage image = ContextLoadImage.withSuccess(
                    loadId, new Date(), new Date(), new StaticApplicationContext(), loadAttributes);
            listener.loadFinished(image);
            loadCount.incrementAndGet();
            return image;
        }
    }
}
