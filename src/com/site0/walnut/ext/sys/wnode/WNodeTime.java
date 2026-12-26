package com.site0.walnut.ext.sys.wnode;

import java.util.Date;

import com.site0.walnut.util.Wtime;

/**
 * wnode 契约所有时间文本的统一格式化中间层。
 *
 * <p>
 * 契约里的时间一律是 UTC 的 {@code yyyy-MM-dd'T'HH:mm:ss}，精确到秒，不带 {@code Z}、
 * 不带时区偏移。{@code serverTime}、{@code init-at}、{@code glanceAt} 等都从这里取格式。
 * </p>
 */
public final class WNodeTime {

    public static final String FMT_UTC = "yyyy-MM-dd'T'HH:mm:ss";

    /**
     * @return 当前服务器时间的 {@code serverTime} 文本
     */
    public static String serverTime() {
        return Wtime.formatUTC(new Date(), FMT_UTC);
    }

    /**
     * @param ams
     *            绝对毫秒时间
     * @return UTC 时间文本（{@code yyyy-MM-dd'T'HH:mm:ss}，不带 Z）
     */
    public static String utc(long ams) {
        return Wtime.formatUTC(new Date(ams), FMT_UTC);
    }

    private WNodeTime() {}

}
