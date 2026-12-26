package com.site0.walnut.ext.sys.wnode.schema;

import java.util.Locale;

import com.site0.walnut.util.Ws;

/**
 * 根据 JDBC URL 选择数据库 schema 查询实现。
 *
 * <p>
 * 约定：MySQL 是默认实现；{@code jdbc:postgresql:} 走 PG 实现。{@code type} 与
 * {@code database} 两个字段也从 JDBC URL 解析（如
 * {@code jdbc:mysql://127.0.0.1:3306/demo} → {@code mysql} / {@code demo}）。
 * </p>
 *
 */
public final class WNodeSchemaProviders {

    /**
     * @param jdbcUrl
     *            JDBC URL
     * @return schema 查询实现（默认 MySQL）
     */
    public static WNodeSchemaProvider of(String jdbcUrl) {
        String type = typeOf(jdbcUrl);
        if ("postgresql".equalsIgnoreCase(type)) {
            return new WNodePgsqlSchemaProvider();
        }
        return new WNodeMysqlSchemaProvider();
    }

    /**
     * @param jdbcUrl
     *            JDBC URL
     * @return JDBC 协议类型名，如 {@code mysql}、{@code postgresql}
     */
    public static String typeOf(String jdbcUrl) {
        if (Ws.isBlank(jdbcUrl)) {
            return null;
        }
        String url = jdbcUrl.trim();
        if (!url.regionMatches(true, 0, "jdbc:", 0, 5)) {
            return null;
        }
        int pos = url.indexOf(':', 5);
        if (pos < 0) {
            return null;
        }
        return url.substring(5, pos).toLowerCase(Locale.ROOT);
    }

    /**
     * @param jdbcUrl
     *            JDBC URL
     * @return URL 里的数据库名（去掉查询参数）
     */
    public static String databaseOf(String jdbcUrl) {
        if (Ws.isBlank(jdbcUrl)) {
            return null;
        }
        String url = jdbcUrl.trim();
        int p = url.indexOf("://");
        if (p < 0) {
            return null;
        }
        int start = p + 3;
        int slash = url.indexOf('/', start);
        if (slash < 0) {
            return null;
        }
        int end = slash + 1;
        while (end < url.length()) {
            char c = url.charAt(end);
            if ('?' == c || ';' == c) {
                break;
            }
            end++;
        }
        String name = url.substring(slash + 1, end);
        return Ws.isBlank(name) ? null : name;
    }

    private WNodeSchemaProviders() {}

}
