package com.site0.walnut.ext.sys.wnode;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.TimeZone;

import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.box.WnBox;
import com.site0.walnut.api.box.WnBoxContext;
import com.site0.walnut.api.box.WnBoxService;
import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.WnContext;
import com.site0.walnut.util.WnConfig;

/**
 * 以一个域用户的身份跑一条控制台命令，并拿到 stdout/stderr。
 */
final class WNodeExec {

    static class Result {

        final String stdout;

        final String stderr;

        Result(String stdout, String stderr) {
            this.stdout = stdout;
            this.stderr = stderr;
        }
    }

    static Result execAs(WnServiceHolder services, WnUser user, String cmd) {
        WnLoginApi auth = services.getLoginApi();
        WnIo io = services.getIo();
        int du = auth.getSessionDuration(false);
        WnSession se = auth.createSession(user, Wn.SET_RUN, du);
        // 临时会话没有登录时设置的当前目录；app init 收尾会恢复 PWD
        String home = user.getHomePath();
        if (null != home) {
            se.getEnv().put("PWD", home);
        }
        WnContext wc = Wn.WC();
        WnSession oldSe = wc.getSession();
        WnUser oldMe = wc.getMe();
        TimeZone oldTz = wc.getTimeZone();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        WnBoxService boxes = services.getBoxApi();
        int timeout = 5000;
        WnConfig conf = services.getConfig();
        if (null != conf) {
            timeout = conf.getInt("box-alloc-timeout", timeout);
        }

        WnBox box = null;
        try {
            box = boxes.alloc(timeout);
            WnBoxContext bc = new WnBoxContext(services, new NutMap());
            bc.io = io;
            bc.session = se;
            box.setStdin(null);
            box.setStdout(out);
            box.setStderr(err);
            box.setup(bc);
            wc.setSession(se);
            box.run(cmd);
            return new Result(out.toString(StandardCharsets.UTF_8),
                              err.toString(StandardCharsets.UTF_8));
        }
        finally {
            if (null != box) {
                boxes.free(box);
            }
            wc.setSession(oldSe);
            wc.setMe(oldMe);
            wc.setTimeZone(oldTz);
            auth.removeSession(se);
        }
    }

    private WNodeExec() {}

}
