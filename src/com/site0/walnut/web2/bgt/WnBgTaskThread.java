package com.site0.walnut.web2.bgt;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.nutz.lang.random.R;
import org.nutz.lang.random.StringGenerator;
import org.nutz.lang.util.ByteInputStream;
import com.site0.walnut.log.WnLog;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.lock.WnLockBusyException;
import com.site0.walnut.api.lock.WnLockFailException;
import com.site0.walnut.ext.sys.task.WnSysTask;
import com.site0.walnut.ext.sys.task.WnSysTaskApi;
import com.site0.walnut.ext.sys.task.WnSysTaskException;
import com.site0.walnut.ext.sys.task.WnSysTaskQuery;
import com.site0.walnut.impl.srv.WnBoxRunning;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wlang;
import com.site0.walnut.util.Wlog;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.WnConfig;
import com.site0.walnut.util.WnRun;
import com.site0.walnut.web2.service.WnServiceFactory;

/**
 * 系统后台任务消费线程（对应旧 {@code WnBgRunTaskConsumer}）。
 * <p>
 * 与旧实现的差别：线程自己持有 {@link WnServiceFactory} 引用取服务，不依赖 Nutz； 停机语义继承 {@link WnBgThread}（发信号 +
 * 死等，在跑的批次必须跑完）。
 */
public class WnBgTaskThread extends WnBgThread {

    private static final WnLog log = Wlog.getBG_TASK();

    private static final StringGenerator sg = R.sg(8);

    private final WnSysTaskApi taskApi;

    private final WnLoginApi auth;

    private final WnRun run;

    private final WnSession rootSession;

    private final WnServiceHolder services;

    /**
     * 在跑的任务：任务线程 -> 任务槽（描述 + 开始时间）。停机心跳与 stuck 告警都靠它，
     * 否则只能看到「还在等」，看不到在等谁、等了多久。
     */
    private final Map<Thread, TaskSlot> inFlight = new ConcurrentHashMap<>();

    /**
     * 单个任务的登记信息（#508）。{@link #nextWarnAt} 只在这个类的消费线程里读写。
     */
    private static class TaskSlot {

        final String desc;

        final long startAt;

        /** 下一次该打 stuck 告警的时间点；只由 BGT_TASK 线程读写 */
        long nextWarnAt;

        TaskSlot(String desc, long startAt, long nextWarnAt) {
            this.desc = desc;
            this.startAt = startAt;
            this.nextWarnAt = nextWarnAt;
        }
    }

    /** 任务卡住多久算「stuck」告警；来自 {@code bgt-task-stuck-ms}，默认 30 分钟 */
    private final long stuckMs;

    /** 等待任务时的检查间隔；来自 {@code bgt-task-stuck-tick-ms}，默认 60 秒，<=0 关闭 */
    private final long stuckTickMs;

    public WnBgTaskThread(WnServiceFactory factory, WnRun run, WnSession rootSession) {
        super("BGT_TASK");
        this.taskApi = factory.getServiceHolder().getTaskApi();
        this.auth = factory.getServiceHolder().getLoginApi();
        this.run = run;
        this.rootSession = rootSession;
        this.services = factory.getServiceHolder();

        // #508: 阈值可配；holder 还没配 config 时（单测/早期启动）走默认值
        long stuck = 30 * 60 * 1000L;
        long tick = 60 * 1000L;
        WnConfig conf = services.getConfig();
        if (null != conf) {
            stuck = conf.getLong("bgt-task-stuck-ms", stuck);
            tick = conf.getLong("bgt-task-stuck-tick-ms", tick);
        }
        this.stuckMs = Math.max(0, stuck);
        this.stuckTickMs = Math.max(0, tick);
    }

    @Override
    public String describeInFlight() {
        if (inFlight.isEmpty()) {
            return "-";
        }
        List<String> descs = new ArrayList<>(inFlight.size());
        for (TaskSlot slot : inFlight.values()) {
            descs.add(slot.desc);
        }
        return inFlight.size() + " running: " + String.join(" | ", descs);
    }

    /**
     * 扫一遍在跑的任务，超阈值的打一条 WARN（#508）。只告警，不打断、不杀线程。
     * <p>
     * 同一个任务不刷屏：首次超阈值打一条，之后每隔一个阈值再打一条（30 / 60 / 90 分钟）。
     */
    void checkStuckTasks() {
        if (stuckMs <= 0 || inFlight.isEmpty()) {
            return;
        }
        long now = Wn.now();
        for (Map.Entry<Thread, TaskSlot> en : inFlight.entrySet()) {
            TaskSlot slot = en.getValue();
            if (now < slot.nextWarnAt) {
                continue;
            }
            Thread t = en.getKey();
            long sec = (now - slot.startAt) / 1000;
            log.warnf("task stuck: thread=%s, elapsed=%ds, task=%s", t.getName(), sec, slot.desc);
            slot.nextWarnAt = now + stuckMs;
        }
    }

    /**
     * 等待本轮任务线程结束。停机时收到中断也不打断任务，等它们自然跑完。
     * <p>
     * 抽成独立方法便于单测覆盖（见 #497）。
     *
     * @param rtList
     *            本轮启动的任务线程
     * @return 等待期间是否收到过中断（通常来自 {@link #shutdown()}）
     */
    static boolean waitForTasks(List<Thread> rtList) {
        return waitForTasks(rtList, 0, null);
    }

    /**
     * 同上，但等待期间每隔 {@code tickMs} 回调一次 {@code onTick}（#508 用它检查 stuck）。
     * <p>
     * {@code tickMs <= 0} 时退回无超时的 {@code join()}，行为与旧版一致。
     *
     * @param rtList
     *            本轮启动的任务线程
     * @param tickMs
     *            检查间隔；<=0 表示不检查
     * @param onTick
     *            每次等待超时后的回调；可为 null
     * @return 等待期间是否收到过中断
     */
    static boolean waitForTasks(List<Thread> rtList, long tickMs, Runnable onTick) {
        boolean interrupted = false;
        for (Thread t : rtList) {
            while (t.isAlive()) {
                try {
                    if (tickMs > 0) {
                        t.join(tickMs);
                    }
                    else {
                        t.join();
                    }
                }
                catch (InterruptedException e) {
                    interrupted = true;
                    log.info("waitForTasks interrupted, waiting for running tasks to finish");
                }
                // 还没结束就说明这一片时间内它没跑完：顺手检查是不是卡住了
                if (tickMs > 0 && t.isAlive() && null != onTick) {
                    try {
                        onTick.run();
                    }
                    catch (Throwable e) {
                        // 检查本身出错不能影响任务等待
                        log.warn("fail to check stuck tasks", e);
                    }
                }
            }
        }
        return interrupted;
    }

    @Override
    public void run() {
        Wn.bindServices(services);
        // 准备上下文信息
        Wn.WC().setSession(rootSession);

        // 一次最多消费 1000 个任务
        WnSysTaskQuery q = new WnSysTaskQuery();
        q.setLimit(1000);

        // 进入主循环
        while (!isStopping()) {
            try {
                // 确保会话是激活的
                auth.touchSession(rootSession);

                // 全部弹出
                List<WnSysTask> tasks = taskApi.popAllTasks(q);
                int N = null == tasks ? 0 : tasks.size();

                // 没有更多任务，那么就睡久一点: 1 分钟
                if (0 == N) {
                    taskApi.waitForMoreTask(60000);
                    continue;
                }
                log.infof("pop: task=%s", N);

                // #505: 出队即删除，任务在开始执行前就已经不在队列里了。
                // 万一进程被硬杀（SIGKILL / OOM / 断电），队列里再也找不到它们，
                // 只能靠这几行日志把弹出来的任务补回去 —— 所以弹出就记下来。
                if (log.isInfoEnabled()) {
                    for (int k = 0; k < N; k++) {
                        WnSysTask t = tasks.get(k);
                        log.infof("pop[%d]: id=%s : %s", k, t.meta.id(), t.toString());
                    }
                }

                // 准备一个 Thread 列表，一起执行
                List<Thread> rtList = new ArrayList<>(tasks.size());
                // 一个任务一个错误槽位：下标即任务下标（见 #501）
                WnSysTaskException[] errors = new WnSysTaskException[tasks.size()];

                // 准备线程
                for (int i = 0; i < tasks.size(); i++) {
                    WnSysTask task = tasks.get(i);
                    // 得到任务的用户
                    String userName = task.meta.getString("user");
                    // 不能先赋 null 再在 try 里赋值：那样 user 就不是 effectively final，
                    // 下面匿名 Runnable 捕获它会编译失败
                    WnUser user;
                    try {
                        user = auth.checkUser(userName);
                    }
                    catch (Throwable e) {
                        // 注意：warnf 走 log.warn(String)，带不了异常，栈会丢；
                        // 要留栈必须用 warn(Object, Throwable)
                        if (log.isWarnEnabled()) {
                            String msg = String.format("task-%d: checkUser Failed, unm=%s : %s",
                                                       i,
                                                       userName,
                                                       task.toString());
                            log.warn(msg, e);
                        }
                        continue;
                    }
                    String userId = null;
                    if (null != user) {
                        userId = user.getId();
                    }

                    if (log.isInfoEnabled()) {
                        log.infof("task-%d: uid=%s,unm=%s : %s",
                                  i,
                                  userId,
                                  userName,
                                  task.toString());
                    }

                    // 准备执行
                    InputStream ins = new ByteInputStream(task.input);
                    String threadName = "Task-Runer-" + i + "-" + sg.next();
                    int threadI = i;
                    // TODO 这里需要采用平台虚拟线程
                    // TODO 执行失败，要不要重新加回队列？ 来一个重试次数啥的
                    Thread rt = new Thread(new Runnable() {
                        public void run() {
                            try {
                                if (log.isDebugEnabled()) {
                                    log.debugf("_run.createRuning: user(%s)=%s, cmd=%s",
                                               user.getId(),
                                               user.getName(),
                                               task.meta.getString("command"));
                                }

                                WnBoxRunning running = run.createRunning(true);

                                if (log.isDebugEnabled()) {
                                    log.debugf("runTask: user(%s)=%s, cmd=%s",
                                               user.getId(),
                                               user.getName(),
                                               task.meta.getString("command"));
                                }

                                taskApi.runTask(running, task.meta, user, ins);
                            }
                            catch (WnSysTaskException e) {
                                errors[threadI] = e;
                            }
                            catch (Throwable e) {
                                WnSysTaskException e2 = new WnSysTaskException(e);
                                errors[threadI] = e2;
                                log.warnf("Task[%d] failed: %s", threadI, task.meta.name());
                            }
                            // 收尾：不管怎么结束，都要从在跑清单里摘掉（#506）
                            finally {
                                inFlight.remove(Thread.currentThread());
                            }
                        }
                    }, threadName);
                    // 守护线程：极端情况下（任务内部吞掉中断）也不阻塞 JVM 退出
                    rt.setDaemon(true);
                    rtList.add(rt);
                    // #508: 登记开始时间，供 stuck 告警判断；描述沿用 toString，含 name/user/command
                    long startAt = Wn.now();
                    inFlight.put(rt, new TaskSlot(task.toString(), startAt, startAt + stuckMs));
                }

                // 启动线程
                log.infof("start thread x %d", N);
                for (Thread t : rtList) {
                    t.start();
                }

                // 等待线程执行完毕（任务自然跑完；停机只在当前批结束后退出）
                log.infof("join thread x %d", N);
                boolean interrupted = waitForTasks(rtList, stuckTickMs, this::checkStuckTasks);

                // 处理线程的错误
                int errCount = 0;
                for (int i = 0; i < errors.length; i++) {
                    WnSysTaskException e = errors[i];
                    if (null != e) {
                        errCount++;
                        String msg = String.format("Run Task[%d] Error", i);
                        log.warn(msg, e);
                    }
                }
                log.infof("errCount=%d", errCount);

                // 停机中断：当前批已经等完，直接退出主循环
                if (interrupted) {
                    break;
                }

                // 任务执行完毕后休息 1ms，释放一下 CPU
                Wlang.quiteSleep(1);
            }
            catch (WnSysTaskException e) {
                Throwable e2 = e.getCause();
                // 加锁失败，大多数情况是其他节点的 Task 线程正在搞事情
                if (e2 instanceof WnLockFailException) {
                    long ms = R.random(300, 10000);
                    log.infof("Fail to tryLoack, sleep %dms to retry", ms);
                    Wlang.quiteSleep(ms);
                }
                // 忙锁：大家都很抢啊，多等一会儿
                else if (e2 instanceof WnLockBusyException) {
                    long ms = R.random(1000, 5000);
                    log.infof("Fail to askLoack, sleep %dms to retry", ms);
                    Wlang.quiteSleep(ms);
                }
                // 就是一个退出指令
                else if (e2 != null && e2 instanceof InterruptedException) {
                    break;
                }
                // 其他错误就打印一下
                else {
                    log.warn("Other WnSysTaskException", e);
                    Wlang.quiteSleep(1);
                }
            }
            catch (Throwable e) {
                Throwable e2 = e.getCause();
                // 就是一个退出指令
                if (e instanceof InterruptedException
                    || (e2 != null && e2 instanceof InterruptedException)) {
                    break;
                }
                log.warn("Other Error", e);
                Wlang.quiteSleep(1);
            }
        }
        // 退出日志
        log.info("quit safely");
    }

}
