package com.site0.walnut.web2.bgt;

import com.site0.walnut.log.WnLog;
import com.site0.walnut.util.Wlog;
import com.site0.walnut.util.WnStop;

/**
 * 后台线程基类（#506）。
 * <p>
 * 约定：
 * <ul>
 * <li>不另设 stopping 字段，停机判断统一走 {@link #isStopping()}；</li>
 * <li>{@link #shutdown()} 发中断后<b>死等</b>，直到线程真正结束，才算停完；</li>
 * <li>{@link #shutdown()} 只能由 {@code WnWebBoot.destroy()} 所在线程调用，
 * 不要在后台线程自己的 {@code run()} 里调（自己 join 自己会永久阻塞，本类直接返回兜底）。</li>
 * </ul>
 */
public class WnBgThread extends Thread {

    private static final WnLog log = Wlog.getMAIN();

    /**
     * {@link #shutdown()} 死等时每片的等待时长；每片结束打一条心跳。
     */
    protected long heartbeatMs = 30000;

    public WnBgThread(String name) {
        super(name);
        this.setDaemon(true);
    }

    /**
     * 统一停机判断：进程信号 或 线程中断。
     * <p>
     * 用 {@code isInterrupted()} 而不是 {@code Thread.interrupted()}：后者会清中断位，
     * 停机判断应当可以重复读。
     *
     * @return true 表示应当退出主循环
     */
    protected boolean isStopping() {
        return WnStop.isStopping() || isInterrupted();
    }

    /**
     * 当前在忙什么，给心跳日志用。
     *
     * @return 简短描述；没有具体内容时返回 {@code "-"}
     */
    public String describeInFlight() {
        return "-";
    }

    /**
     * 优雅停止：发中断 + 死等，直到线程结束；幂等。
     * <p>
     * 等待期间自己被中断也继续等（中断只是催，不代表可以走）。
     */
    public void shutdown() {
        // 自己等自己会永久阻塞
        if (Thread.currentThread() == this) {
            log.warnf("%s: shutdown() 由自身线程调用，直接返回（不能自 join）", getName());
            return;
        }
        if (!this.isAlive()) {
            return;
        }
        // 先发中断，叫醒 wait()/sleep() 里的线程；之后就是死等，不设上限
        this.interrupt();
        long t0 = System.currentTimeMillis();
        while (this.isAlive()) {
            try {
                this.join(heartbeatMs);
            }
            catch (InterruptedException e) {
                // 只管继续等
            }
            if (this.isAlive()) {
                long sec = (System.currentTimeMillis() - t0) / 1000;
                log.warnf("%s 仍在收尾 %ds，在跑: %s", getName(), sec, describeInFlight());
            }
        }
        log.infof("%s stopped (waited %dms)", getName(), System.currentTimeMillis() - t0);
    }

}
