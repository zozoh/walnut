package com.site0.walnut.web2.bgt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.After;
import org.junit.Test;

import com.site0.walnut.util.Wlang;
import com.site0.walnut.util.WnStop;

/**
 * #506: 后台线程基类 {@link WnBgThread} 的停机语义。
 */
public class WnBgThreadTest {

    @After
    public void cleanup() {
        WnStop.reset();
    }

    /** 可被 interrupt 打断的短睡：Wlang.quiteSleep 会吞掉中断，不能用来测停机 */
    private static void park() {
        try {
            Thread.sleep(5);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 停机判断必须看进程信号，不能只靠 interrupt：真正的任务线程是
     * {@code WnBgTaskThread} 的子线程，收不到 interrupt。
     */
    @Test(timeout = 8000)
    public void base_loop_exits_on_stop_signal_without_interrupt() throws Exception {
        CountDownLatch exited = new CountDownLatch(1);
        WnBgThread t = new WnBgThread("test-signal-loop") {
            @Override
            public void run() {
                while (!isStopping()) {
                    park();
                }
                exited.countDown();
            }
        };
        t.start();

        WnStop.request();

        assertTrue("#506: 发出 WnStop 后主循环必须在 2s 内自己退出（不依赖 interrupt）",
                   exited.await(2, TimeUnit.SECONDS));
        t.join(2000);
    }

    /**
     * shutdown() 死等期间自己被中断，不能放弃等待（中断只说明有人催，不代表可以走）。
     */
    @Test(timeout = 15000)
    public void shutdown_keeps_waiting_when_caller_is_interrupted() throws Exception {
        AtomicBoolean bodyDone = new AtomicBoolean(false);
        WnBgThread t = new WnBgThread("test-slow-body") {
            @Override
            public void run() {
                park();
                Wlang.quiteSleep(400);
                bodyDone.set(true);
            }
        };
        t.start();

        CountDownLatch shutdownReturned = new CountDownLatch(1);
        Thread caller = new Thread(() -> {
            t.shutdown();
            shutdownReturned.countDown();
        }, "test-shutdown-caller");
        caller.start();

        Thread.sleep(100);
        caller.interrupt();

        assertTrue("#506: shutdown() 被中断也必须继续等，实际提前返回",
                   shutdownReturned.await(3, TimeUnit.SECONDS));
        assertFalse("#506: shutdown() 返回时线程必须已经结束，实际还活着", t.isAlive());
        assertTrue("业务线程应当跑完自己的 400ms", bodyDone.get());
    }

    /**
     * 自己在 run() 里调 shutdown() 不能自 join 永久阻塞（Issue 明确警告过）。
     */
    @Test(timeout = 15000)
    public void shutdown_from_own_thread_must_return() throws Exception {
        AtomicBoolean returned = new AtomicBoolean(false);
        WnBgThread t = new WnBgThread("test-self-shutdown") {
            @Override
            public void run() {
                shutdown();
                returned.set(true);
            }
        };
        t.start();
        t.join(4000);

        assertTrue("#506: 自身线程调用 shutdown() 必须直接返回，不能自 join 死锁",
                   returned.get());
    }

    /**
     * 四个后台线程统一继承基类，否则 shutdown()/停机判断各写一套，永远对不齐。
     */
    @Test
    public void four_background_threads_extend_the_base() {
        List<Class<?>> classes = Arrays.asList(WnBgTaskThread.class,
                                               WnBgScheduleThread.class,
                                               WnBgCronThread.class,
                                               WnExpiObjTableCleaner.class);
        for (Class<?> c : classes) {
            assertTrue("#506: " + c.getSimpleName() + " 应当继承 WnBgThread",
                       WnBgThread.class.isAssignableFrom(c));
        }
    }
}
