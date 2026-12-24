package org.wheel.context;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.StaticApplicationContext;

import java.util.Date;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextLoadImageTest {

    private final Logger logger = (Logger) LoggerFactory.getLogger(ContextLoadImage.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void captureLog() {
        logger.setLevel(Level.INFO);
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void releaseLog() {
        logger.detachAppender(appender);
        logger.setLevel(null);
    }

    @Test
    void closingFailedImageLogsMessageWithoutStackTrace() {
        ContextLoadImage image = ContextLoadImage.withFailure(
                "v1", new Date(), new Date(), new IllegalStateException("boom"), new HashMap<>());

        image.closeContext();

        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals(Level.INFO, event.getLevel());
        assertTrue(event.getFormattedMessage().contains("v1"), event.getFormattedMessage());
        assertTrue(event.getFormattedMessage().contains("boom"), event.getFormattedMessage());
        assertNull(event.getThrowableProxy());
    }

    @Test
    void closingSuccessfulImageClosesContext() {
        StaticApplicationContext context = new StaticApplicationContext();
        context.refresh();
        ContextLoadImage image = ContextLoadImage.withSuccess(
                "v1", new Date(), new Date(), context, new HashMap<>());

        image.closeContext();

        assertFalse(context.isActive());
        assertTrue(image.isContextClosed());
        assertTrue(appender.list.isEmpty());
    }
}
