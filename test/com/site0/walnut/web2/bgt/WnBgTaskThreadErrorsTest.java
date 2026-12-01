package com.site0.walnut.web2.bgt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.core.bean.WnIoObj;
import com.site0.walnut.ext.sys.task.WnSysTask;
import com.site0.walnut.ext.sys.task.WnSysTaskApi;
import com.site0.walnut.ext.sys.task.WnSysTaskException;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.WnRun;
import com.site0.walnut.web2.service.WnServiceFactory;

/**
 * #501: 一批任务里，非 0 号任务抛 {@link WnSysTaskException} 时不能把任务线程炸掉。
 * <p>
 * 触发路径：{@code WnBgTaskThread.run()} 用 {@code errors[threadI]} 收集每个任务的错误，
 * 而错误数组长度固定为 1。N=2 且 1 号任务失败时，catch 块里自己抛
 * {@code ArrayIndexOutOfBoundsException}，任务线程直接死亡，错误被吞掉，errCount 也不对。
 * <p>
 * 本用例不碰数据库：{@link WnServiceFactory} / {@link WnRun} 都是 mock，任务 API 是假实现，
 * 只驱动 {@code run()} 的真实批次调度路径。
 */
public class WnBgTaskThreadErrorsTest {

    /** 任务线程死亡时的未捕获异常（默认处理器只对无人处理的线程生效） */
    private final List<Throwable> uncaught = new CopyOnWriteArrayList<>();

    private Thread.UncaughtExceptionHandler oldHandler;

    /** 捕获 BG_TASK 日志，用来观察 errCount / 错误内容 */
    private CapturingAppender captor;

    private org.apache.logging.log4j.core.Logger bgtLogger;

    private Level oldLevel;

    /** 假的任务 API：第一批弹 2 个任务，第二批弹“没有更多”，1 号任务抛错 */
    static class FakeTaskApi implements WnSysTaskApi {

        final List<WnSysTask> batch;

        int pops;

        final List<String> ran = new CopyOnWriteArrayList<>();

        FakeTaskApi(List<WnSysTask> batch) {
            this.batch = batch;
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
        public void runTask(com.site0.walnut.api.WnAuthExecutable runer,
                            WnObj oTask,
                            WnUser user,
                            InputStream input)
                throws WnSysTaskException {
            ran.add(oTask.getString("command"));
            // 1 号任务失败，0 号成功
            if ("boom".equals(oTask.getString("command"))) {
                throw new WnSysTaskException("boom-task");
            }
        }

        @Override
        public WnSysTask popTask(com.site0.walnut.ext.sys.task.WnSysTaskQuery q) {
            return null;
        }

        @Override
        public List<WnSysTask> popAllTasks(com.site0.walnut.ext.sys.task.WnSysTaskQuery q)
                throws WnSysTaskException {
            if (pops++ == 0) {
                return batch;
            }
            // 让主循环干净退出（run() 的 catch 对 InterruptedException 是 break）
            throw new WnSysTaskException(new InterruptedException("test-stop"));
        }

        @Override
        public WnObj checkTask(String id) {
            return null;
        }

        @Override
        public List<WnObj> listTasks(com.site0.walnut.ext.sys.task.WnSysTaskQuery q) {
            return new ArrayList<>();
        }
    }

    static class CapturingAppender extends AbstractAppender {

        final List<String> lines = new CopyOnWriteArrayList<>();

        /** 日志里带的异常；用来断言「栈真的进日志了」，而不是只有一行文字 */
        final List<Throwable> thrown = new CopyOnWriteArrayList<>();

        CapturingAppender() {
            super("test-captor", null, PatternLayout.createDefaultLayout(), false, null);
        }

        @Override
        public void append(LogEvent event) {
            lines.add(event.getMessage().getFormattedMessage());
            if (null != event.getThrown()) {
                thrown.add(event.getThrown());
            }
        }
    }

    static WnSysTask task(String name, String cmd) {
        return task(name, cmd, "bob");
    }

    static WnSysTask task(String name, String cmd, String user) {
        WnIoObj o = new WnIoObj();
        o.name(name);
        o.put("user", user);
        o.put("command", cmd);
        return new WnSysTask(o, new byte[0]);
    }

    @Before
    public void setup() {
        oldHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> uncaught.add(e));

        bgtLogger = (org.apache.logging.log4j.core.Logger) LogManager.getLogger("BG_TASK");
        // errCount 是 info、错误是 warn：用例不依赖 conf/log4j2.xml 当前级别
        oldLevel = bgtLogger.getLevel();
        Configurator.setLevel("BG_TASK", Level.DEBUG);
        captor = new CapturingAppender();
        captor.start();
        bgtLogger.addAppender(captor);
    }

    @After
    public void cleanup() {
        bgtLogger.removeAppender(captor);
        captor.stop();
        Configurator.setLevel("BG_TASK", oldLevel);
        Thread.setDefaultUncaughtExceptionHandler(oldHandler);
        Wn.Ctx.clear();
    }

    @Test(timeout = 20000)
    public void second_task_failure_must_not_kill_task_thread() throws Exception {
        WnUser user = mock(WnUser.class);
        when(user.getId()).thenReturn("u1");
        when(user.getName()).thenReturn("bob");

        WnLoginApi auth = mock(WnLoginApi.class);
        when(auth.checkUser(anyString())).thenReturn(user);

        WnServiceHolder holder = new WnServiceHolder();
        holder.setLoginApi(auth);
        FakeTaskApi taskApi = new FakeTaskApi(Arrays.asList(task("t0", "ok"), task("t1", "boom")));
        holder.setTaskApi(taskApi);

        WnServiceFactory factory = mock(WnServiceFactory.class);
        when(factory.getServiceHolder()).thenReturn(holder);

        WnRun run = mock(WnRun.class);

        WnBgTaskThread bgt = new WnBgTaskThread(factory, run, null);
        bgt.start();
        bgt.join(10000);

        assertFalse("BGT_TASK 应该在批次跑完后自己退出", bgt.isAlive());
        assertTrue("#501: 任务线程不应被未捕获异常炸掉，实际 "
                   + uncaught,
                   uncaught.isEmpty());
        assertTrue("两个任务都该被执行过，实际 " + taskApi.ran, taskApi.ran.size() == 2);
        assertTrue("#501: 1 号任务的错误应当可见，实际日志 " + captor.lines,
                   captor.lines.stream().anyMatch(l -> l.contains("Run Task[1] Error")));
        assertTrue("#501: errCount 应当是 1，实际日志 " + captor.lines,
                   captor.lines.stream().anyMatch(l -> l.contains("errCount=1")));
    }

    /**
     * 任务用户查不到（checkUser 抛异常）时，只跳过这一个任务，同批其它任务照常执行。
     * <p>
     * 之前 checkUser 没有包裹：它在「准备线程」阶段抛异常，直接跳出整个批次准备循环，
     * 而 popAllTasks 早已把任务出队删除 → 整批任务无声消失。
     */
    @Test(timeout = 20000)
    public void missing_user_skips_only_that_task() throws Exception {
        WnUser user = mock(WnUser.class);
        when(user.getId()).thenReturn("u1");
        when(user.getName()).thenReturn("bob");

        WnLoginApi auth = mock(WnLoginApi.class);
        when(auth.checkUser("bob")).thenReturn(user);
        when(auth.checkUser("ghost")).thenThrow(com.site0.walnut.api.err.Er.create("e.auth.account.noexists",
                                                                                  "ghost"));

        WnServiceHolder holder = new WnServiceHolder();
        holder.setLoginApi(auth);
        FakeTaskApi taskApi = new FakeTaskApi(Arrays.asList(task("t0", "ok", "bob"),
                                                           task("t1", "boom", "ghost")));
        holder.setTaskApi(taskApi);

        WnServiceFactory factory = mock(WnServiceFactory.class);
        when(factory.getServiceHolder()).thenReturn(holder);

        WnBgTaskThread bgt = new WnBgTaskThread(factory, mock(WnRun.class), null);
        bgt.start();
        bgt.join(10000);

        assertFalse("BGT_TASK 应该在批次跑完后自己退出", bgt.isAlive());
        assertTrue("任务线程不应被未捕获异常炸掉，实际 " + uncaught, uncaught.isEmpty());
        assertTrue("用户查不到的那个任务应当被跳过，实际执行了 " + taskApi.ran,
                   taskApi.ran.size() == 1 && taskApi.ran.contains("ok"));
        assertTrue("应当留下 checkUser 失败的日志，实际 " + captor.lines,
                   captor.lines.stream().anyMatch(l -> l.contains("checkUser Failed")));
        assertTrue("checkUser 的异常必须进日志（warnf 带不了栈，要用 warn(Object,Throwable)），实际 thrown="
                   + captor.thrown,
                   !captor.thrown.isEmpty());
    }

    /** 这一条是防护性检查：确认用例本身能观察到 AIOOBE，而不是无声通过 */
    @Test(timeout = 20000)
    public void harness_can_observe_uncaught_throwable() throws Exception {
        Thread t = new Thread(() -> {
            throw new ArrayIndexOutOfBoundsException("sanity");
        });
        t.start();
        t.join(3000);
        assertTrue("未捕获异常钩子没生效，用例不可信", uncaught.size() == 1);
    }
}
