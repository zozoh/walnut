package com.site0.walnut.log;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * RM-NUTZ-11 日志封装冒烟：确认 {@link WnLogs} 入口可用且 {@code infof} 可打印。
 */
public class WnLogsTest {

    private static final String THROWABLE_LOGGER = "WnLogsTest";

    private org.apache.logging.log4j.core.Logger logger;

    private Level oldLevel;

    private CapturingAppender captor;

    static class CapturingAppender extends AbstractAppender {

        final List<String> lines = new CopyOnWriteArrayList<>();

        final List<Throwable> thrown = new CopyOnWriteArrayList<>();

        CapturingAppender() {
            super("wnlogs-test-captor", null, PatternLayout.createDefaultLayout(), false, null);
        }

        @Override
        public void append(LogEvent event) {
            lines.add(event.getMessage().getFormattedMessage());
            if (null != event.getThrown()) {
                thrown.add(event.getThrown());
            }
        }
    }

    @Before
    public void setup() {
        logger = (org.apache.logging.log4j.core.Logger) LogManager.getLogger(THROWABLE_LOGGER);
        oldLevel = logger.getLevel();
        Configurator.setLevel(THROWABLE_LOGGER, Level.DEBUG);
        captor = new CapturingAppender();
        captor.start();
        logger.addAppender(captor);
    }

    @After
    public void cleanup() {
        logger.removeAppender(captor);
        captor.stop();
        Configurator.setLevel(THROWABLE_LOGGER, oldLevel);
    }

    @Test
    public void smoke() {
        WnLog main = WnLogs.getMain();
        assertNotNull(main);
        assertNotNull(WnLogs.getApp());
        assertNotNull(WnLogs.getCmd());
        main.infof("WnLogs smoke %s", "ok");
        WnLogs.get("TEST").info("WnLogs smoke info");
        WnLogs.getCmd().debugf("WnLogs smoke debug %d", 1);
    }

    /**
     * 对齐 Nutz 日志习惯：xxxf 的最后一个参数是 Throwable 时，异常栈也要进日志。
     */
    @Test
    public void warnf_with_trailing_throwable_logs_stacktrace() {
        WnLog log = WnLogs.get(THROWABLE_LOGGER);
        IllegalStateException ex = new IllegalStateException("boom at cmd_mkdir");

        log.warnf("box failed: %s", "mkdir hello", ex);

        assertEquals(1, captor.lines.size());
        assertTrue(captor.lines.get(0).contains("box failed: mkdir hello"));
        assertEquals("warnf 末尾的 Throwable 应作为异常栈传给 log4j2",
                     1,
                     captor.thrown.size());
        assertEquals(ex, captor.thrown.get(0));
    }

    @Test
    public void log_with_trailing_throwable_logs_stacktrace() {
        WnLog log = WnLogs.get(THROWABLE_LOGGER);
        RuntimeException ex = new RuntimeException("boom at WnIoRegistrar");

        log.log(WnLogs.LEVEL_WARN, "registrar failed: %s", "mime.properties", ex);

        assertEquals(1, captor.lines.size());
        assertTrue(captor.lines.get(0).contains("registrar failed: mime.properties"));
        assertEquals(1, captor.thrown.size());
        assertEquals(ex, captor.thrown.get(0));
    }

}
