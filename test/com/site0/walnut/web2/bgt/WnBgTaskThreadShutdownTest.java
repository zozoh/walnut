package com.site0.walnut.web2.bgt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.After;
import org.junit.Test;

import com.site0.walnut.api.WnAuthExecutable;
import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.core.bean.WnIoObj;
import com.site0.walnut.ext.sys.task.WnSysTask;
import com.site0.walnut.ext.sys.task.WnSysTaskApi;
import com.site0.walnut.ext.sys.task.WnSysTaskException;
import com.site0.walnut.ext.sys.task.WnSysTaskQuery;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.WnRun;
import com.site0.walnut.util.WnStop;
import com.site0.walnut.web2.service.WnServiceFactory;

/**
 * #506: {@link WnBgTaskThread} 的停机语义 —— 在跑的任务必须等完，不能 5s 就放弃。
 * <p>
 * 不碰数据库：factory / run 都是 mock，任务 API 是假实现。
 */
public class WnBgTaskThreadShutdownTest {

    /** 假的任务 API：第一批弹 1 个慢任务，之后当作“没有更多” */
    static class SlowTaskApi implements WnSysTaskApi {

        final List<WnSysTask> batch;

        final long taskMs;

        final CountDownLatch entered = new CountDownLatch(1);

        final AtomicBoolean popped = new AtomicBoolean();

        SlowTaskApi(List<WnSysTask> batch, long taskMs) {
            this.batch = batch;
            this.taskMs = taskMs;
        }

        @Override
        public void notifyForNewTaskComing() {}

        @Override
        public void waitForMoreTask(long waitInMs) {}

        @Override
        public WnSysTask addTask(WnObj oTask, byte[] input) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void removeTask(WnObj oTask) {}

        @Override
        public void runTask(WnAuthExecutable runer, WnObj oTask, WnUser user, InputStream input)
                throws WnSysTaskException {
            entered.countDown();
            try {
                Thread.sleep(taskMs);
            }
            catch (InterruptedException e) {
                // 按 #506 的契约：任务线程不收停机中断，由任务自己在循环里看 sys.isStopping()
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public WnSysTask popTask(WnSysTaskQuery q) {
            return null;
        }

        @Override
        public List<WnSysTask> popAllTasks(WnSysTaskQuery q) throws WnSysTaskException {
            if (popped.compareAndSet(false, true)) {
                return batch;
            }
            // 让主循环干净退出
            throw new WnSysTaskException(new InterruptedException("test-stop"));
        }

        @Override
        public WnObj checkTask(String id) {
            return null;
        }

        @Override
        public List<WnObj> listTasks(WnSysTaskQuery q) {
            return new ArrayList<>();
        }
    }

    private WnBgTaskThread bgt;

    @After
    public void cleanup() {
        WnStop.reset();
        if (null != bgt && bgt.isAlive()) {
            bgt.shutdown();
        }
        Wn.Ctx.clear();
    }

    static WnSysTask task(String name, String cmd) {
        WnIoObj o = new WnIoObj();
        o.name(name);
        o.put("user", "bob");
        o.put("command", cmd);
        return new WnSysTask(o, new byte[0]);
    }

    private WnBgTaskThread newBgTaskThread(WnSysTaskApi taskApi) {
        WnUser user = mock(WnUser.class);
        when(user.getId()).thenReturn("u1");
        when(user.getName()).thenReturn("bob");

        WnLoginApi auth = mock(WnLoginApi.class);
        when(auth.checkUser(anyString())).thenReturn(user);

        WnServiceHolder holder = new WnServiceHolder();
        holder.setLoginApi(auth);
        holder.setTaskApi(taskApi);

        WnServiceFactory factory = mock(WnServiceFactory.class);
        when(factory.getServiceHolder()).thenReturn(holder);

        WnRun run = mock(WnRun.class);
        return new WnBgTaskThread(factory, run, null);
    }

    /**
     * 核心：一个 6 秒的任务，shutdown() 必须等它跑完才返回。
     */
    @Test(timeout = 40000)
    public void shutdown_waits_for_running_task() throws Exception {
        SlowTaskApi taskApi = new SlowTaskApi(Collections.singletonList(task("t0", "sleep-6000")),
                                              6000);
        bgt = newBgTaskThread(taskApi);
        bgt.start();
        assertTrue("测试前提：任务应当已经开始", taskApi.entered.await(5, TimeUnit.SECONDS));

        long t0 = System.currentTimeMillis();
        bgt.shutdown();
        long cost = System.currentTimeMillis() - t0;

        assertFalse("#506: shutdown() 返回时后台线程必须已经结束（死等，不是 5s 后放弃）",
                    bgt.isAlive());
        assertTrue("应当等满 6s 的任务，实际只等了 " + cost + "ms", cost >= 5500);
    }

    /**
     * 心跳要能看到“在等谁”：在跑期间 {@code describeInFlight()} 里得有任务命令。
     */
    @Test(timeout = 30000)
    public void describeInFlight_reports_running_task() throws Exception {
        SlowTaskApi taskApi = new SlowTaskApi(Collections.singletonList(task("t0", "sleep-1500")),
                                              1500);
        bgt = newBgTaskThread(taskApi);
        bgt.start();
        assertTrue("测试前提：任务应当已经开始", taskApi.entered.await(5, TimeUnit.SECONDS));

        // 现在 WnBgTaskThread 还是直接 extends Thread，没有 describeInFlight()；
        // 用反射探测，红的时候能落到“缺少方法”这条断言上，而不是整包编译失败。
        Method describe = null;
        try {
            describe = WnBgTaskThread.class.getMethod("describeInFlight");
        }
        catch (NoSuchMethodException ignored) {
            // 交给下面的断言报告
        }
        assertNotNull("#506: WnBgTaskThread 必须继承 WnBgThread 并提供 describeInFlight()", describe);

        String desc = null;
        long deadline = System.currentTimeMillis() + 1000;
        while (System.currentTimeMillis() < deadline) {
            desc = (String) describe.invoke(bgt);
            if (null != desc && desc.contains("sleep-1500")) {
                break;
            }
            Thread.sleep(20);
        }

        assertTrue("#506: 停机心跳必须能说出在跑谁，实际 [" + desc + "]",
                   null != desc && desc.contains("sleep-1500"));
    }
}
