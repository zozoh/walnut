package com.site0.walnut.ext.sys.wnode;

import java.util.function.Supplier;

import org.nutz.lang.util.Proton;

import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.io.WnRace;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.Wlang;

/**
 * wnode 服务内部用的 IO 小工具。
 *
 * <p>
 * 服务的调用者可能是本机 HTTP（没有登录会话）或拿到 wnode 角色的控制台用户，所以服务自身的
 * 读写统一走特权上下文；以域主身份执行命令则交给 {@link WNodeExec}。
 * </p>
 */
final class WNodeIo {

    static <T> T noSecurity(WnIo io, Supplier<T> action) {
        return Wn.WC().nosecurity(io, new Proton<T>() {
            @Override
            protected T exec() {
                return action.get();
            }
        });
    }

    static void noSecurity(WnIo io, Runnable action) {
        noSecurity(io, () -> {
            action.run();
            return Boolean.TRUE;
        });
    }

    /**
     * 只刷新对象的 {@code lm}，不改变内容与其它元数据。
     */
    static WnObj touch(WnIo io, WnObj o) {
        io.appendMeta(o, Wlang.map("lm", Wn.now()));
        return io.checkById(o.id());
    }

    /**
     * 有则覆盖内容，无则创建；成功后刷新 {@code lm} 并返回最新对象。
     */
    static WnObj saveText(WnIo io, String path, String text) {
        WnObj o = io.fetch(null, path);
        if (null == o) {
            o = io.createIfExists(null, path, WnRace.FILE);
        }
        io.writeText(o, text);
        return touch(io, o);
    }

    /**
     * 有则覆盖内容，无则创建；成功后刷新 {@code lm} 并写入 {@code expi = now + ttlMs}。
     */
    static WnObj saveText(WnIo io, String path, String text, long ttlMs) {
        WnObj o = io.fetch(null, path);
        if (null == o) {
            o = io.createIfExists(null, path, WnRace.FILE);
        }
        io.writeText(o, text);
        long now = Wn.now();
        org.nutz.lang.util.NutMap meta = Wlang.map("lm", now);
        if (ttlMs > 0) {
            meta.put("expi", now + ttlMs);
        }
        io.appendMeta(o, meta);
        return io.checkById(o.id());
    }

    private WNodeIo() {}

}
