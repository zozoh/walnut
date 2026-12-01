package com.site0.walnut.web2.bgt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.After;
import org.junit.Test;

import com.site0.walnut.util.WnStop;
import com.site0.walnut.web2.boot.WnWebBoot;
import com.site0.walnut.web2.service.WnServiceFactory;

/**
 * #506: {@code WnWebBoot.destroy()} 的顺序 —— 先发停机信号，四个后台线程都停了才 depose。
 */
public class WnWebBootDestroyTest {

    private final List<WnBgThread> threads = new ArrayList<>();

    @After
    public void cleanup() {
        WnStop.reset();
        for (WnBgThread t : threads) {
            if (t.isAlive()) {
                t.interrupt();
            }
        }
    }

    /**
     * 造一个“收到进程信号才走”的后台线程，退出时记下自己看到的是信号还是纯中断。
     */
    private WnBgThread bgThread(String name, AtomicBoolean sawSignal) {
        WnBgThread t = new WnBgThread(name) {
            @Override
            public void run() {
                while (!WnStop.isStopping() && !isInterrupted()) {
                    try {
                        Thread.sleep(5);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                sawSignal.set(WnStop.isStopping());
            }
        };
        threads.add(t);
        return t;
    }

    private static void inject(WnWebBoot boot, String field, Thread t) throws Exception {
        Field f = WnWebBoot.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(boot, t);
    }

    private WnWebBoot newBoot() {
        return new WnWebBoot(mock(WnServiceFactory.class));
    }

    private void injectAll(WnWebBoot boot,
                           Thread bgtTask,
                           Thread bgtSchedule,
                           Thread bgtCron,
                           Thread expiCleaner)
            throws Exception {
        inject(boot, "bgtTask", bgtTask);
        inject(boot, "bgtSchedule", bgtSchedule);
        inject(boot, "bgtCron", bgtCron);
        inject(boot, "expiCleaner", expiCleaner);
    }

    /**
     * destroy() 的第一步必须是 {@link WnStop#request()}：线程退出时要能看到信号。
     */
    @Test(timeout = 20000)
    public void destroy_requests_stop_signal_before_stopping_threads() throws Exception {
        WnStop.reset();

        AtomicBoolean sawA = new AtomicBoolean();
        AtomicBoolean sawB = new AtomicBoolean();
        AtomicBoolean sawC = new AtomicBoolean();
        AtomicBoolean sawD = new AtomicBoolean();
        WnBgThread a = bgThread("test-bgt-task", sawA);
        WnBgThread b = bgThread("test-bgt-schedule", sawB);
        WnBgThread c = bgThread("test-bgt-cron", sawC);
        WnBgThread d = bgThread("test-expi-clean", sawD);
        a.start();
        b.start();
        c.start();
        d.start();

        WnWebBoot boot = newBoot();
        injectAll(boot, a, b, c, d);
        boot.destroy();

        assertTrue("#506: destroy() 必须先 WnStop.request() 再停线程", sawA.get());
        assertTrue("#506: BGT_SCHEDULE 退出时也应看到停机信号", sawB.get());
        assertTrue("#506: BGT_CRON 退出时也应看到停机信号", sawC.get());
        assertTrue("#506: BGT_EXPI_CLEAN 退出时也应看到停机信号", sawD.get());
        assertTrue("#506: destroy() 之后进程处于停机态", WnStop.isStopping());
    }

    /**
     * factory.depose() 一定发生在四个线程都结束之后。
     */
    @Test(timeout = 20000)
    public void depose_runs_after_all_background_threads_stopped() throws Exception {
        WnStop.reset();

        AtomicBoolean sawA = new AtomicBoolean();
        AtomicBoolean sawB = new AtomicBoolean();
        AtomicBoolean sawC = new AtomicBoolean();
        AtomicBoolean sawD = new AtomicBoolean();
        WnBgThread a = bgThread("test-bgt-task", sawA);
        WnBgThread b = bgThread("test-bgt-schedule", sawB);
        WnBgThread c = bgThread("test-bgt-cron", sawC);
        WnBgThread d = bgThread("test-expi-clean", sawD);
        a.start();
        b.start();
        c.start();
        d.start();

        WnServiceFactory factory = mock(WnServiceFactory.class);
        AtomicBoolean anyAliveAtDepose = new AtomicBoolean(true);
        doAnswer(inv -> {
            anyAliveAtDepose.set(threads.stream().anyMatch(Thread::isAlive));
            return null;
        }).when(factory).depose();

        WnWebBoot boot = new WnWebBoot(factory);
        injectAll(boot, a, b, c, d);
        boot.destroy();

        assertFalse("#506: depose() 时还有后台线程在跑，Mongo 会被从脚下抽走",
                    anyAliveAtDepose.get());
    }
}
