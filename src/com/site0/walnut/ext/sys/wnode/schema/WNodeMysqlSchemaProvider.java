package com.site0.walnut.ext.sys.wnode.schema;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import com.site0.walnut.api.err.Er;

/**
 * MySQL 方言的 schema 查询实现。
 *
 * <p>
 * 元数据来自 {@code information_schema}；视图取 {@code SHOW CREATE VIEW} 的语句原文。
 * MySQL 是默认实现。
 * </p>
 */
public class WNodeMysqlSchemaProvider extends AbstractWNodeSchemaProvider {

    @Override
    public String getType() {
        return "mysql";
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
        return Er.create("e.wnode.not_implemented", "WNodeMysqlSchemaProvider." + method);
    }

}
