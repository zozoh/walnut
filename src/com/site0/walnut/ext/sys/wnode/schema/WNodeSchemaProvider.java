package com.site0.walnut.ext.sys.wnode.schema;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * 数据库 schema 查询的方言接口。
 *
 * <p>
 * 不同数据库各有自己的元数据查询 SQL；实现类把整库（所有基础表、所有视图）的 schema
 * 读出来，转换成统一的标准 {@link WNodeSchemaDefinition}。数据源按 JDBC URL 选择实现，
 * 见 {@link WNodeSchemaProviders}。
 * </p>
 */
public interface WNodeSchemaProvider {

    /**
     * @return JDBC 的协议类型名，如 {@code mysql}、{@code postgresql}
     */
    String getType();

    /**
     * @param jdbcUrl
     *            JDBC URL
     * @return 本实现是否能处理这个 URL
     */
    boolean supports(String jdbcUrl);

    /**
     * 查询整库 schema，并转换成标准 schema 描述对象。
     *
     * @param conn
     *            已连接到目标数据库的 JDBC 连接；实现不得关闭它
     * @return 标准 schema 描述对象
     * @throws SQLException
     *             查询失败
     */
    WNodeSchemaDefinition load(Connection conn) throws SQLException;

}
