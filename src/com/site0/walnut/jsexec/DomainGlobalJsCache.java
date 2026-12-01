package com.site0.walnut.jsexec;

import java.util.concurrent.ConcurrentHashMap;

import javax.script.Bindings;
import javax.script.Compilable;
import javax.script.ScriptEngine;
import javax.script.ScriptException;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.log.WnLog;
import com.site0.walnut.util.JsExecContext;
import com.site0.walnut.util.Wlang;
import com.site0.walnut.util.Wlog;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.Ws;

/**
 * 按域缓存 {@code ~/jsbin/_g.js} 的编译结果（#503）。
 * <p>
 * 每次取用都会 {@code fetch} 元数据（{@code WnIoCacheWrapper} 有 3 秒对象缓存，
 * 命中时成本接近 0）；慢路进锁后会再取一次，避免把锁外的旧快照写回缓存。据此做三档处理：
 * <ol>
 * <li>没有 {@code _g.js}：返回可调用的 no-op，{@code _g.js} 是可选的；</li>
 * <li>快路：{@code mtime} 或 {@code len} 变了，立即重编译；</li>
 * <li>兜底：距上次编译超过 30 秒，无条件重编译一次，
 * 兜住「等长覆盖 / 时间戳被保留」这类元数据漏判。</li>
 * </ol>
 * 首次加载 / 元数据变化打 INFO；仅 30 秒兜底触发的重编译打 TRACE，
 * 避免有流量的域每 30 秒一条 INFO。
 * <p>
 * 同一 path 的重编译在 holder 上串行化并做二次检查；holder 字段全部 volatile，
 * 避免旧实现 {@code HashMap} + 非 volatile 值的安全发布问题。
 */
public class DomainGlobalJsCache {

    /**
     * 兜底重编译间隔：mtime / len 都没变时，最多 30 秒后也会用上新内容。
     * <p>
     * 故意写成常量：这是实现细节，不提供配置项。
     */
    private static final long RELOAD_MS = 30_000L;

    /**
     * 域里没有 _g.js 时的兜底函数
     */
    private static final String NOOP_JS = "(function(){})";

    private static final WnLog log = Wlog.getCMD();

    /**
     * 键就是 {@code /home/{domain}/jsbin/_g.js}
     */
    private final ConcurrentHashMap<String, Holder> cache;

    /**
     * 每个引擎编译一次 no-op 即可复用
     */
    private final ConcurrentHashMap<ScriptEngine, Object> noopCache;

    public DomainGlobalJsCache() {
        cache = new ConcurrentHashMap<>();
        noopCache = new ConcurrentHashMap<>();
    }

    public Object getGlobalJs(ScriptEngine engine, JsExecContext jsc) {
        String aph = jsc.path("~/jsbin/_g.js");
        WnObj oJs = jsc.fetch(aph);

        // 没有 _g.js 的域必须继续正常工作：给个空函数即可，不写缓存也不打日志
        if (null == oJs) {
            return getNoop(engine);
        }

        long mtime = oJs.lastModified();
        long len = oJs.len();
        Holder holder = holderOf(aph);

        // 快路：文件没变，且没到 30 秒兜底时间
        if (isFresh(holder, mtime, len, Wn.now())) {
            return holder.fn;
        }

        // 同一 path 只让一个线程重编译；二次检查避免并发时重复编译
        synchronized (holder) {
            // 锁外的元数据可能已经旧了：慢路在锁内重取一次，避免把旧快照写回 holder
            WnObj cur = jsc.fetch(aph);
            if (null == cur) {
                return getNoop(engine);
            }
            long nowMtime = cur.lastModified();
            long nowLen = cur.len();

            if (isFresh(holder, nowMtime, nowLen, Wn.now())) {
                return holder.fn;
            }

            String jss = jsc.readText(aph);
            if (Ws.isBlank(jss)) {
                String detail = String.format("empty _g.js : path=%s, len=%s", aph, nowLen);
                throw Er.create("e.jsc.g.empty", detail);
            }

            // 编译原因：首次加载 / mtime 或 len 变化 / 30 秒兜底
            String reason;
            if (null == holder.fn) {
                reason = "first";
            }
            else if (holder.mtime != nowMtime || holder.len != nowLen) {
                reason = "meta";
            }
            else {
                reason = "timeout";
            }

            Object fn = compile(engine, jss);
            holder.fn = fn;
            holder.mtime = nowMtime;
            holder.len = nowLen;
            holder.loadedAt = Wn.now();

            String sha1 = Wlang.sha1(jss);
            if ("timeout".equals(reason)) {
                // 30 秒兜底通常会重编译同一份内容，默认级别下不打，避免每 30 秒一条 INFO
                log.tracef("_g.js compiled: path=%s, len=%s, mtime=%s, sha1=%s, reason=%s",
                           aph,
                           nowLen,
                           nowMtime,
                           sha1,
                           reason);
            }
            else {
                log.infof("_g.js compiled: path=%s, len=%s, mtime=%s, sha1=%s, reason=%s",
                          aph,
                          nowLen,
                          nowMtime,
                          sha1,
                          reason);
            }
            return fn;
        }
    }

    public void clearGlobalJs(JsExecContext jsc) {
        String aph = jsc.path("~/jsbin/_g.js");
        cache.remove(aph);
    }

    private Holder holderOf(String aph) {
        Holder holder = cache.get(aph);
        if (null == holder) {
            Holder neu = new Holder();
            Holder old = cache.putIfAbsent(aph, neu);
            holder = null == old ? neu : old;
        }
        return holder;
    }

    private boolean isFresh(Holder holder, long mtime, long len, long now) {
        return null != holder.fn
                && holder.mtime == mtime
                && holder.len == len
                && now - holder.loadedAt < RELOAD_MS;
    }

    private Object getNoop(ScriptEngine engine) {
        return noopCache.computeIfAbsent(engine, eng -> compile(eng, NOOP_JS));
    }

    private Object compile(ScriptEngine engine, String jss) {
        Bindings bindings = engine.createBindings();
        try {
            return ((Compilable) engine).compile(jss).eval(bindings);
        }
        catch (ScriptException e) {
            throw Er.wrap(e);
        }
    }

    /**
     * 一个 path 的缓存项。volatile 保证快路读到的 fn 是安全发布过的。
     */
    private static class Holder {

        private volatile Object fn;

        private volatile long mtime;

        private volatile long len;

        private volatile long loadedAt;

    }
}
