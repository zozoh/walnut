package com.site0.walnut.web2.controller;

import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.After;
import org.junit.Test;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.mvc.WnMvcContext;
import com.site0.walnut.mvc.WnMvcView;
import com.site0.walnut.util.Wn;

/**
 * /a/load must fall back to /app when an earlier APP_PATH segment is a broken link/mount.
 */
public class AppLoadFallbackTest {

    static class TestController extends AbstractAppController {
        WnObj find(WnMvcContext ctx, String appName) {
            return _find_app_home(ctx, appName);
        }

        @Override
        public WnMvcView handle(WnMvcContext ctx) {
            return null;
        }
    }

    @After
    public void clearWc() {
        Wn.Ctx.clear();
    }

    @Test
    public void broken_first_app_path_must_fall_back_to_app() {
        WnSession se = mock(WnSession.class);
        when(se.getEnv()).thenReturn(new NutMap("APP_PATH", "/rs/ti/app:/app"));
        when(se.getTicket()).thenReturn("test-ticket");
        when(se.isSameTicket("test-ticket")).thenReturn(true);
        Wn.WC().setSession(se);

        WnMvcContext ctx = mock(WnMvcContext.class);
        WnIo io = mock(WnIo.class);
        when(ctx.io()).thenReturn(io);

        when(io.fetch(isNull(), eq("/rs/ti/app/wn-term")))
            .thenThrow(Er.create("e.io.obj.noexists"));
        WnObj home = mock(WnObj.class);
        when(io.fetch(isNull(), eq("/app/wn-term"))).thenReturn(home);

        WnObj found = new TestController().find(ctx, "wn-term");

        assertSame(home, found);
        verify(io).fetch(isNull(), eq("/rs/ti/app/wn-term"));
        verify(io).fetch(isNull(), eq("/app/wn-term"));
    }
}
