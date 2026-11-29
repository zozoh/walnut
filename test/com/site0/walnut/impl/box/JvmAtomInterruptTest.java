package com.site0.walnut.impl.box;

import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.junit.After;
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
 * #497: an interrupted command must leave an observable trace instead of failing silently.
 */
public class JvmAtomInterruptTest {

    @After
    public void clearWc() {
        Wn.Ctx.clear();
    }

    @Test
    public void interrupted_command_must_not_be_silent() {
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
        jef.get("__init__"); // initialize the internal executor map
        jef.put("boom", new JvmExecutor() {
            @Override
            public void exec(WnSystem sys, String[] args) throws Exception {
                throw new InterruptedException("boom");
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
        assertTrue("interrupted command must leave e.cmd.interrupted, actual err=["
                   + errText
                   + "]",
                   errText.contains("e.cmd.interrupted"));
    }
}
