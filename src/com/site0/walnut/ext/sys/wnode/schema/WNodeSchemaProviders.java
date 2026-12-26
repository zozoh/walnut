package com.site0.walnut.ext.sys.wnode.schema;

import com.site0.walnut.api.err.Er;

/**
 * 根据 JDBC URL 选择数据库 schema 查询实现。
 *
 * <p>
 * 约定：MySQL 是默认实现；{@code jdbc:postgresql:} 走 PG 实现。{@code type} 与
 * {@code database} 两个字段也从 JDBC URL 解析（如
 * {@code jdbc:mysql://127.0.0.1:3306/demo} → {@code mysql} / {@code demo}）。
 * </p>
 *
 * <p>
 * TODO 目前是接口骨架，业务逻辑尚未实现（方法会抛 {@code e.wnode.not_implemented}）。
 * </p>
 */
public final class WNodeSchemaProviders {

    /**
     * @param jdbcUrl
     *            JDBC URL
     * @return schema 查询实现（默认 MySQL）
     */
    public static WNodeSchemaProvider of(String jdbcUrl) {
        throw __notYet("of");
    }

    /**
     * @param jdbcUrl
     *            JDBC URL
     * @return JDBC 协议类型名，如 {@code mysql}、{@code postgresql}
     */
    public static String typeOf(String jdbcUrl) {
        throw __notYet("typeOf");
    }

    /**
     * @param jdbcUrl
     *            JDBC URL
     * @return URL 里的数据库名（去掉查询参数）
     */
    public static String databaseOf(String jdbcUrl) {
        throw __notYet("databaseOf");
    }

    private static RuntimeException __notYet(String method) {
        return Er.create("e.wnode.not_implemented", "WNodeSchemaProviders." + method);
    }

    private WNodeSchemaProviders() {}

}
