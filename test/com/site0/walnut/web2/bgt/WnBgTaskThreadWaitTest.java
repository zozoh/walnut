package com.site0.walnut.web2.bgt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

/**
 * #497: the normal wait policy must not interrupt tasks running longer than 3 seconds.
 */
public class WnBgTaskThreadWaitTest {

    @Test(timeout = 8000)
    public void long_task_should_not_be_interrupted_by_normal_wait() throws Exception {
        AtomicBoolean interrupted = new AtomicBoolean(false);
        Thread task = new Thread(() -> {
            try {
                Thread.sleep(3500);
            }
            catch (InterruptedException e) {
                interrupted.set(true);
            }
        }, "test-long-task");
        task.start();

        boolean waitInterrupted = WnBgTaskThread.waitForTasks(Collections.singletonList(task));

        task.join(2000);
        assertFalse("long-running task must not be interrupted by normal wait",
                    interrupted.get());
        assertFalse("no shutdown interrupt was sent", waitInterrupted);
    }

    @Test(timeout = 5000)
    public void interrupt_must_wait_for_running_task() throws Exception {
        AtomicBoolean taskInterrupted = new AtomicBoolean(false);
        Thread task = new Thread(() -> {
            try {
                Thread.sleep(1000);
            }
            catch (InterruptedException e) {
                taskInterrupted.set(true);
            }
        }, "test-shutdown-task");
        task.start();

        AtomicBoolean waitInterrupted = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread waiter = new Thread(() -> {
            try {
                waitInterrupted.set(WnBgTaskThread.waitForTasks(Collections.singletonList(task)));
            }
            catch (Throwable e) {
                error.set(e);
            }
        }, "test-waiter");
        waiter.start();

        Thread.sleep(100);
        waiter.interrupt();
        waiter.join(3000);

        assertNull("waitForTasks must not fail on shutdown interrupt: " + error.get(),
                   error.get());
        assertTrue("waitForTasks should report the shutdown interrupt", waitInterrupted.get());
        assertFalse("running task must not be interrupted during shutdown",
                    taskInterrupted.get());
    }
}
