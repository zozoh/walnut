package com.site0.walnut.ext.sys.wnode;

import java.util.Date;

import com.site0.walnut.util.Wtime;

/**
 * wnode 契约里的两种时间文本。
 *
 * <ul>
 * <li>{@code serverTime}：ISO-8601 UTC，精确到秒，带 <code>Z</code>；</li>
 * <li>{@code init-at} / {@code glanceAt}：UTC，精确到秒，不带时区后缀
 * （{@code yyyy-MM-dd'T'HH:mm:ss}）。</li>
 * </ul>
 *
 * <p>
 * 后两种遵循仓库存量习惯：产物、manifest、状态里的时间一律 UTC 且不带偏移。
 * </p>
 */
public final class WNodeTime {

    private static final String FMT_UTC = "yyyy-MM-dd'T'HH:mm:ss'Z'";

    private static final String FMT_NO_OFFSET = "yyyy-MM-dd'T'HH:mm:ss";

    /**
     * @return 当前服务器时间的 {@code serverTime} 文本
     */
    public static String serverTime() {
        return Wtime.formatUTC(new Date(), FMT_UTC);
    }

    /**
     * @param ams
     *            绝对毫秒时间
     * @return {@code serverTime} 文本
     */
    public static String utc(long ams) {
        return Wtime.formatUTC(new Date(ams), FMT_UTC);
    }

    /**
     * @param ams
     *            绝对毫秒时间
     * @return {@code init-at} / {@code glanceAt} 文本（UTC，无时区后缀）
     */
    public static String noOffset(long ams) {
        return Wtime.formatUTC(new Date(ams), FMT_NO_OFFSET);
    }

    private WNodeTime() {}

}
