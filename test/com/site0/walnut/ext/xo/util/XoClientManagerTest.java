package com.site0.walnut.ext.xo.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.core.bean.WnIoObj;
import com.site0.walnut.ext.xo.builder.XoClientBuilder;
import com.site0.walnut.ext.xo.provider.XoClientProvider;

/**
 * 回归用例：两个线程同时首次取同一个 client。
 *
 * 老实现里二次检查写成 clients.get(name)，而写入用 key = "home::name"， 检查永远落空 —— 第二个线程会再 build 一份，并把第一份覆盖掉。
 */
public class XoClientManagerTest {

    static class FakeWrapper extends XoClientWrapper<String> {

        FakeWrapper(String key) {
            super(key);
        }

        @Override
        protected void _close_client(String client) {}
    }

    @Test
    public void two_threads_first_get_build_once() throws Exception {
        AtomicInteger builds = new AtomicInteger();
        CountDownLatch inFirstBuild = new CountDownLatch(1);
        CountDownLatch releaseFirstBuild = new CountDownLatch(1);

        XoClientProvider<String> provider = new XoClientProvider<String>() {

            @Override
            public XoClientBuilder<String> getBuilder(WnIo io, WnObj oHome, String name) {
                return new XoClientBuilder<String>() {

                    @Override
                    public XoClientWrapper<String> build() {
                        int n = builds.incrementAndGet();
                        // 第一个 build 卡住，让第二个线程也走到锁外那一步
                        if (n == 1) {
                            inFirstBuild.countDown();
                            try {
                                releaseFirstBuild.await(5, TimeUnit.SECONDS);
                            }
                            catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                        }
                        FakeWrapper w = new FakeWrapper(name);
                        w.setExpiredAt(Long.MAX_VALUE);
                        return w;
                    }
                };
            }
        };

        XoClientManager<String> mgr = new XoClientManager<String>(provider);
        WnObj oHome = new WnIoObj().path("/home/x");

        @SuppressWarnings("unchecked")
        final XoClientWrapper<String>[] got = new XoClientWrapper[2];
        Thread t1 = new Thread(() -> got[0] = mgr.getClient(null, oHome, "cos"), "xo-1");
        t1.start();
        assertTrue("第一个线程没进 build", inFirstBuild.await(2, TimeUnit.SECONDS));

        Thread t2 = new Thread(() -> got[1] = mgr.getClient(null, oHome, "cos"), "xo-2");
        t2.start();
        // 给 t2 足够时间做完锁外 get、停在监视器上
        Thread.sleep(200);

        releaseFirstBuild.countDown();

        t1.join(5000);
        t2.join(5000);

        assertEquals("并发首取只应该 build 一次", 1, builds.get());
        assertSame("两个线程应该拿到同一个 client", got[0], got[1]);
    }
}
