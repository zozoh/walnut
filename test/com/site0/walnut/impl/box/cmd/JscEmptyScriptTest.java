package com.site0.walnut.impl.box.cmd;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import org.junit.After;
import org.junit.Test;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.impl.box.JvmBoxInput;
import com.site0.walnut.impl.box.JvmBoxOutput;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;

/**
 * #497 P2: jsc must fail loudly when the script content is empty.
 */
public class JscEmptyScriptTest {

    @After
    public void clearWc() {
        Wn.Ctx.clear();
    }

    @Test
    public void empty_script_must_fail_loudly() throws Exception {
        NutMap env = new NutMap();
        env.put("HOME", "/home/tester");
        env.put("PWD", "/home/tester");

        WnSession se = mock(WnSession.class);
        when(se.getEnv()).thenReturn(env);
        when(se.getTicket()).thenReturn("0123456789abcdef0123456789");
        when(se.getMyName()).thenReturn("tester");
        when(se.getUser()).thenReturn(mock(WnUser.class));
        when(se.getSite()).thenReturn(null);

        WnObj oJs = mock(WnObj.class);
        when(oJs.name()).thenReturn("empty.js");

        WnIo io = mock(WnIo.class);
        when(io.fetch(isNull(), eq("/home/tester/empty.js"))).thenReturn(oJs);
        when(io.readText(oJs)).thenReturn("");

        WnServiceHolder holder = new WnServiceHolder();
        holder.setLoginApi(mock(WnLoginApi.class));

        WnSystem sys = new WnSystem(holder);
        sys.io = io;
        sys.session = se;
        sys.in = new JvmBoxInput(new ByteArrayInputStream(new byte[0]));
        sys.out = new JvmBoxOutput(new ByteArrayOutputStream());
        sys.err = new JvmBoxOutput(new ByteArrayOutputStream());

        cmd_jsc cmd = new cmd_jsc();
        try {
            cmd.exec(sys, new String[]{"~/empty.js"});
        }
        catch (Exception e) {
            assertEquals("empty script must fail with e.cmd.jsc.empty",
                         "e.cmd.jsc.empty",
                         Er.wrap(e).getKey());
            return;
        }
        fail("empty script must fail with e.cmd.jsc.empty, but returned silently");
    }
}
