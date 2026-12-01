package com.site0.walnut.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * #506: 停机信号 {@link WnStop} 是进程级事实，幂等；jsbin 的 {@code sys.isStopping()} 直接透传。
 */
public class WnStopTest {

    @Before
    public void setup() {
        WnStop.reset();
    }

    @After
    public void cleanup() {
        // 全局静态量：用完必须清，否则污染同一 JVM 里的其它用例
        WnStop.reset();
    }

    @Test
    public void request_sets_stopping() {
        assertFalse("初始状态不该是停机", WnStop.isStopping());
        WnStop.request();
        assertTrue("#506: request() 之后 isStopping() 必须为 true", WnStop.isStopping());
    }

    @Test
    public void request_is_idempotent() {
        WnStop.request();
        WnStop.request();
        WnStop.request();
        assertTrue("#506: 重复 request() 仍是停机状态", WnStop.isStopping());
    }

    @Test
    public void reset_clears_stopping() {
        WnStop.request();
        WnStop.reset();
        assertFalse("#506: reset() 之后应当回到非停机状态（只给测试用）", WnStop.isStopping());
    }

    @Test
    public void jsbin_sys_isStopping_passes_through() {
        JsExecContext sys = mock(JsExecContext.class, CALLS_REAL_METHODS);
        assertFalse("未发信号时 sys.isStopping() 为 false", sys.isStopping());
        WnStop.request();
        assertTrue("#506: sys.isStopping() 必须透传 WnStop，jsbin 才能自己退出",
                   sys.isStopping());
    }
}
