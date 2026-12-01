package com.site0.walnut.util;

/**
 * 进程级停机信号（#506）。
 * <p>
 * 与 boot 是否初始化无关：任务线程 / box 线程 / cmd 都能读到同一个事实。
 * 停机链：{@code WnWebBoot.destroy()} 先 {@link #request()}，再逐个停后台线程，
 * 最后由业务循环自己在安全点退出。
 * <p>
 * 契约：长任务（例如 {@code inbox2} 循环处理邮件）必须在循环里轮询
 * {@code sys.isStopping()}，否则 JVM 只能等它自己跑完。
 */
public final class WnStop {

    private static volatile boolean stopping;

    private WnStop() {}

    /**
     * 发出停机信号；可重复调用。
     */
    public static void request() {
        stopping = true;
    }

    /**
     * 是否已经进入停机流程。
     *
     * @return true 表示应当尽快在安全点退出
     */
    public static boolean isStopping() {
        return stopping;
    }

    /**
     * 清除停机信号；只给测试用（同一 JVM 里反复 boot 时用）。
     */
    public static void reset() {
        stopping = false;
    }

}
