package com.site0.walnut.ext.sys.wnode.schema;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import com.site0.walnut.api.err.Er;

/**
 * PostgreSQL 方言的 schema 查询实现。
 *
 * <p>
 * 元数据来自 {@code pg_catalog} / {@code information_schema}；视图的建视图语句取
 * {@code pg_get_viewdef} / {@code pg_get_indexdef} 等系统函数的结果。PG 没有表存储引擎，
 * {@code defaultEngine} 通常为 {@code null}。
 * </p>
 */
public class WNodePgsqlSchemaProvider extends AbstractWNodeSchemaProvider {

    @Override
    public String getType() {
        return "postgresql";
    }

    @Override
    protected void loadDatabaseDefaults(Connection conn,
                                        WNodeSchemaDefinition definition) {
        throw __notYet("loadDatabaseDefaults");
    }

    @Override
    protected List<WNodeTableSchema> loadTables(Connection conn) throws SQLException {
        throw __notYet("loadTables");
    }

    @Override
    protected List<WNodeViewSchema> loadViews(Connection conn) throws SQLException {
        throw __notYet("loadViews");
    }

    protected RuntimeException __notYet(String method) {
        return Er.create("e.wnode.not_implemented", "WNodePgsqlSchemaProvider." + method);
    }

}
