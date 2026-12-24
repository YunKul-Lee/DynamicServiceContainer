package org.wheel.context;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.context.support.StaticApplicationContext;

import java.util.Date;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Timeout(value = 2, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class DefaultMultiVersionContextContainerTest {

    private final DefaultMultiVersionContextContainer container = new DefaultMultiVersionContextContainer();

    @Test
    void switchesToNewestSuccess() {
        load(success("v1"));
        ContextLoadImage v2 = load(success("v2"));
        container.forceSwitchTo(0);

        assertSame(v2, container.switchToLatestSuccess());
        assertSame(v2, container.current());
    }

    @Test
    void skipsFailedImagesAndKeepsHistory() {
        load(success("v1"));
        ContextLoadImage v2 = load(success("v2"));
        load(failure("v3"));
        load(failure("v4"));
        container.forceSwitchTo(0);

        assertSame(v2, container.switchToLatestSuccess());
        assertSame(v2, container.current());
        assertEquals(4, container.size());
    }

    @Test
    void skipsClosedImages() {
        ContextLoadImage v1 = load(success("v1"));
        load(success("v2")).closeContext();

        assertSame(v1, container.switchToLatestSuccess());
        assertSame(v1, container.current());
    }

    @Test
    void throwsAndKeepsCurrentWhenNothingIsUsable() {
        ContextLoadImage failed = load(failure("v1"));

        assertThrows(IllegalStateException.class, container::switchToLatestSuccess);
        assertSame(failed, container.current());
    }

    @Test
    void throwsWhenHistoryIsEmpty() {
        assertThrows(IllegalStateException.class, container::switchToLatestSuccess);
    }

    private ContextLoadImage load(ContextLoadImage image) {
        container.loadFinished(image);
        return image;
    }

    private static ContextLoadImage success(String id) {
        return ContextLoadImage.withSuccess(id, new Date(), new Date(), new StaticApplicationContext(), new HashMap<>());
    }

    private static ContextLoadImage failure(String id) {
        return ContextLoadImage.withFailure(id, new Date(), new Date(), new RuntimeException(id), new HashMap<>());
    }
}
