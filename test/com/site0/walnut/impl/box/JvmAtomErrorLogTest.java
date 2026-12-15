package com.site0.walnut.impl.box;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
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
import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.box.WnBoxContext;
import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;

/**
 * box 命令执行失败时，BOX 日志必须带异常栈（含 Caused by），才能定位到具体出错的函数。
 */
public class JvmAtomErrorLogTest {

    private CapturingAppender captor;

    private org.apache.logging.log4j.core.Logger boxLogger;

    private Level oldLevel;

    static class CapturingAppender extends AbstractAppender {

        final List<String> lines = new CopyOnWriteArrayList<>();

        final List<Throwable> thrown = new CopyOnWriteArrayList<>();

        CapturingAppender() {
            super("jvm-atom-error-captor",
                  null,
                  PatternLayout.createDefaultLayout(),
                  false,
                  null);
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
        boxLogger = (org.apache.logging.log4j.core.Logger) LogManager.getLogger("BOX");
        oldLevel = boxLogger.getLevel();
        Configurator.setLevel("BOX", Level.DEBUG);
        captor = new CapturingAppender();
        captor.start();
        boxLogger.addAppender(captor);
    }

    @After
    public void cleanup() {
        boxLogger.removeAppender(captor);
        captor.stop();
        Configurator.setLevel("BOX", oldLevel);
        Wn.Ctx.clear();
    }

    @Test
    public void box_command_error_must_log_stacktrace() {
        WnUser user = mock(WnUser.class);
        WnSession se = mock(WnSession.class);
        when(se.getUser()).thenReturn(user);
        when(se.getEnv()).thenReturn(new NutMap());
        when(se.getSite()).thenReturn(null);

        WnServiceHolder holder = new WnServiceHolder();
        holder.setLoginApi(mock(WnLoginApi.class));

        WnBoxContext bc = new WnBoxContext(holder, new NutMap());
        bc.io = mock(WnIo.class);
        bc.session = se;

        JvmExecutorFactory jef = new JvmExecutorFactory();
        jef.setScanPkgs(new String[0]);
        jef.get("__init__");
        jef.put("boom", new JvmExecutor() {
            @Override
            public void exec(WnSystem sys, String[] args) throws Exception {
                throw new RuntimeException("Not implement yet!");
            }
        });

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        JvmAtomRunner runner = new JvmAtomRunner(null);
        runner.jef = jef;
        runner.bc = bc;
        runner.out = out;
        runner.err = err;

        Wn.WC().setSession(se);
        runner.run("boom");

        String errText = err.toString(StandardCharsets.UTF_8);
        assertTrue(errText.contains("Not implement yet!"));
        assertTrue("BOX 日志应包含错误行，实际 " + captor.lines,
                   captor.lines.stream().anyMatch(l -> l.contains("Atom[0] ERROR:")));
        assertTrue("BOX 日志必须带异常栈，实际 thrown=" + captor.thrown,
                   !captor.thrown.isEmpty());
        Throwable thrown = captor.thrown.get(0);
        assertNotNull("应当保留原始异常作为 cause", thrown.getCause());
        assertEquals("Not implement yet!", thrown.getCause().getMessage());
        assertTrue("异常栈应指向抛错的函数，实际 " + throwableTrace(thrown),
                   throwableTrace(thrown).contains("JvmAtomErrorLogTest"));
    }

    static String throwableTrace(Throwable t) {
        StringBuilder sb = new StringBuilder();
        while (null != t) {
            sb.append(t).append('\n');
            for (StackTraceElement ste : t.getStackTrace()) {
                sb.append("    at ").append(ste).append('\n');
            }
            t = t.getCause();
        }
        return sb.toString();
    }
}
