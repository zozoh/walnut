package com.site0.walnut.jsexec;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;

import org.junit.Before;
import org.junit.Test;
import org.nutz.web.WebException;

import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.util.JsExecContext;
import com.site0.walnut.util.Wn;

/**
 * #503: DomainGlobalJsCache 线程安全 + _g.js 自动重载 + 空文件报错。
 * <p>
 * 不连 Mongo：JsExecContext 只 mock {@code path / fetch / readText}，引擎用真实 nashorn。
 */
public class DomainGlobalJsCacheTest {

    private static final String APH = "/home/tester/jsbin/_g.js";

    private static final String G_JS = "(function(sys, log, wn, _) { return {ok: 1}; })";

    private DomainGlobalJsCache cache;

    private ScriptEngine engine;

    private JsExecContext jsc;

    private WnObj oJs;

    private AtomicInteger reads;

    @Before
    public void setUp() {
        cache = new DomainGlobalJsCache();

        engine = new ScriptEngineManager().getEngineByName("nashorn");
        assertNotNull("测试需要真实 nashorn 引擎", engine);

        jsc = mock(JsExecContext.class);
        when(jsc.path("~/jsbin/_g.js")).thenReturn(APH);

        oJs = mock(WnObj.class);
        when(oJs.path()).thenReturn(APH);
        when(oJs.lastModified()).thenReturn(1_000L);
        when(oJs.len()).thenReturn(10L);
        when(jsc.fetch(APH)).thenReturn(oJs);

        reads = new AtomicInteger();
        when(jsc.readText(APH)).thenAnswer(inv -> {
            reads.incrementAndGet();
            return G_JS;
        });
    }

    /**
     * 1) 并发 N 线程取同一 path：不抛异常，且 readText 只调用一次。
     */
    @Test
    public void concurrent_get_compiles_once() throws Exception {
        int n = 8;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        List<Object> results = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < n; i++) {
            Thread t = new Thread(() -> {
                try {
                    start.await();
                    results.add(cache.getGlobalJs(engine, jsc));
                }
                catch (Throwable e) {
                    errors.add(e);
                }
                finally {
                    done.countDown();
                }
            });
            t.setName("gjs-" + i);
            t.start();
        }
        start.countDown();

        assertTrue("并发取 _g.js 应在 10 秒内全部完成", done.await(10, TimeUnit.SECONDS));
        assertTrue("并发取同一 path 不应抛异常: " + errors, errors.isEmpty());
        assertEquals("并发首次加载必须只读一次 _g.js（只断言「不抛」不够）", 1, reads.get());
        assertEquals("所有并发调用都应拿到结果", n, results.size());
        for (Object re : results) {
            assertSame("并发调用应共享同一个编译结果", results.get(0), re);
        }
        assertTrue("缓存必须是线程安全的 ConcurrentHashMap（#503）",
                   cacheStore() instanceof ConcurrentHashMap);
    }

    /**
     * 1.5) 锁外 fetch 拿到旧快照时，锁内重取的新元数据不能被旧值覆盖。
     * <p>
     * 旧实现会把锁外的旧 mtime 写回 holder，第二次取因此再白编译一次。
     */
    @Test
    public void stale_outer_metadata_is_not_written_back() {
        WnObj stale = mock(WnObj.class);
        when(stale.lastModified()).thenReturn(1_000L);
        when(stale.len()).thenReturn(10L);

        WnObj fresh = mock(WnObj.class);
        when(fresh.lastModified()).thenReturn(2_000L);
        when(fresh.len()).thenReturn(10L);

        // 第 1 次：快路拿到 stale，慢路锁内重取拿到 fresh；第 2 次：快路拿到 fresh
        when(jsc.fetch(APH)).thenReturn(stale, fresh, fresh);

        Object first = cache.getGlobalJs(engine, jsc);
        assertEquals("首次取用应编译一次", 1, reads.get());

        Object second = cache.getGlobalJs(engine, jsc);
        assertEquals("锁内应使用重取的新元数据，第二次取不能因旧快照再编译一次", 1, reads.get());
        assertSame("mtime/len 没变时应返回同一个函数", first, second);
    }

    /**
     * 2) fetch 返回的 mtime 变了 → 下一次取要重新编译（readText 次数 +1）。
     */
    @Test
    public void mtime_change_recompiles() {
        Object first = cache.getGlobalJs(engine, jsc);
        assertEquals("首次取用应编译一次", 1, reads.get());

        when(oJs.lastModified()).thenReturn(2_000L);
        Object second = cache.getGlobalJs(engine, jsc);

        assertEquals("mtime 变了，下一次取必须重新编译（readText 次数 +1）", 2, reads.get());
        assertNotSame("mtime 变了应返回新编译的函数", first, second);
    }

    /**
     * 3) mtime / len 都不变、时间推进超过 30 秒 → 也要重新编译。
     */
    @Test
    public void unchanged_meta_reloads_after_30s() {
        Object first = cache.getGlobalJs(engine, jsc);
        assertEquals("首次取用应编译一次", 1, reads.get());

        Object holder = holder(APH);
        assertNotNull("首次加载后应缓存 holder", holder);
        age(holder, 30_001L);

        Object second = cache.getGlobalJs(engine, jsc);

        assertEquals("mtime/len 都不变、但超过 30 秒也必须重新编译（readText 次数 +1）",
                     2,
                     reads.get());
        assertNotSame("30 秒兜底重编译应返回新函数", first, second);
    }

    /**
     * 4) fetch 返回 null → 返回可调用的 no-op，不抛异常。
     */
    @Test
    public void missing_global_js_returns_callable_noop() throws Exception {
        when(jsc.fetch(APH)).thenReturn(null);

        Object noop = cache.getGlobalJs(engine, jsc);

        assertNotNull("域里没有 _g.js 时也必须返回 no-op，不能返回 null", noop);
        engine.put("__g_noop", noop);
        assertEquals("no-op 必须是可调用的 JS 函数",
                     "function",
                     engine.eval("typeof __g_noop"));
        engine.eval("__g_noop()");
        assertEquals("缺失 _g.js 不应读取内容", 0, reads.get());
        assertFalse("缺失 _g.js 不应写入路径缓存（不更新 loadedAt）", cacheStore().containsKey(APH));
    }

    /**
     * 5) readText 返回空串 → 抛 e.jsc.g.empty。
     */
    @Test
    public void empty_global_js_throws() {
        when(oJs.len()).thenReturn(0L);
        when(jsc.readText(APH)).thenReturn("");

        try {
            cache.getGlobalJs(engine, jsc);
            fail("空 _g.js 必须抛 e.jsc.g.empty，不能静默变成 $g=undefined");
        }
        catch (WebException e) {
            assertEquals("空 _g.js 的错误键必须是 e.jsc.g.empty", "e.jsc.g.empty", e.getKey());
            String reason = e.getReasonString();
            assertTrue("错误信息应带 path: " + reason, reason.contains(APH));
            assertTrue("错误信息应带 len: " + reason, reason.contains("len=0"));
        }
    }

    /**
     * 6) clearGlobalJs 之后重新编译。
     */
    @Test
    public void clear_then_recompiles() {
        Object first = cache.getGlobalJs(engine, jsc);
        assertEquals("首次取用应编译一次", 1, reads.get());

        cache.clearGlobalJs(jsc);
        assertFalse("clearGlobalJs 之后路径缓存必须为空", cacheStore().containsKey(APH));

        Object second = cache.getGlobalJs(engine, jsc);

        assertEquals("clearGlobalJs 之后重新取必须重新编译（readText 次数 +1）", 2, reads.get());
        assertNotSame("clearGlobalJs 之后应返回新编译的函数", first, second);
    }

    private Map<String, Object> cacheStore() {
        try {
            Field f = DomainGlobalJsCache.class.getDeclaredField("cache");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) f.get(cache);
            return map;
        }
        catch (Exception e) {
            throw new AssertionError("DomainGlobalJsCache 应有一个 cache 字段（#503）", e);
        }
    }

    private Object holder(String aph) {
        return cacheStore().get(aph);
    }

    /**
     * 把 holder.loadedAt 往过去拨，模拟时间推进；生产代码没有时钟注入口，只能动内部状态。
     */
    private void age(Object holder, long ms) {
        try {
            Field f = holder.getClass().getDeclaredField("loadedAt");
            f.setAccessible(true);
            f.setLong(holder, Wn.now() - ms);
        }
        catch (NoSuchFieldException e) {
            fail("缓存项缺少 loadedAt 字段，无法验证 30 秒兜底重编译（#503）");
        }
        catch (Exception e) {
            throw new AssertionError("无法调整 holder.loadedAt", e);
        }
    }
}
