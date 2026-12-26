package com.site0.walnut.ext.sys.wnode.schema;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import com.site0.walnut.util.Ws;

/**
 * 方言 Schema 查询实现的公共基类。
 *
 * <p>
 * {@link #load(Connection)} 是公共流程：先取数据库默认 charset/collation/engine，再取
 * 基础表与视图，拼成一个 {@link WNodeSchemaDefinition}。方言实现只需提供三段 SQL 的
 * 查询与行转换。
 * </p>
 *
 */
public abstract class AbstractWNodeSchemaProvider implements WNodeSchemaProvider {

    @Override
    public boolean supports(String jdbcUrl) {
        if (Ws.isBlank(jdbcUrl)) {
            return false;
        }
        return jdbcUrl.startsWith("jdbc:" + this.getType() + ":");
    }

    @Override
    public WNodeSchemaDefinition load(Connection conn) throws SQLException {
        WNodeSchemaDefinition definition = new WNodeSchemaDefinition();
        this.loadDatabaseDefaults(conn, definition);
        List<WNodeTableSchema> tables = this.loadTables(conn, definition);
        List<WNodeViewSchema> views = this.loadViews(conn, definition);
        definition.setTables(tables);
        definition.setViews(views);
        return definition;
    }

    /**
     * 读取数据库默认字符集、默认排序规则、默认存储引擎，写入 {@code definition}。
     */
    protected abstract void loadDatabaseDefaults(Connection conn,
                                                 WNodeSchemaDefinition definition)
            throws SQLException;

    /**
     * 查询所有基础表（不含视图），返回已按表名排序、字段/索引/外键已按契约规则整理的 POJO。
     */
    protected abstract List<WNodeTableSchema> loadTables(Connection conn,
                                                         WNodeSchemaDefinition definition)
            throws SQLException;

    /**
     * 查询所有视图（按视图名排序），返回 {@code {name, createSql}}。
     */
    protected abstract List<WNodeViewSchema> loadViews(Connection conn,
                                                       WNodeSchemaDefinition definition)
            throws SQLException;

}
