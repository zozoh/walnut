package com.site0.walnut.ext.sys.wnode.schema;

/**
 * 一个视图的 schema 描述对象。
 */
public class WNodeViewSchema {

    private String name;

    /**
     * SHOW CREATE VIEW 的建表语句（PG 为等价的建视图语句）。
     */
    private String createSql;

    public WNodeViewSchema() {}

    public WNodeViewSchema(String name, String createSql) {
        this.name = name;
        this.createSql = createSql;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCreateSql() {
        return createSql;
    }

    public void setCreateSql(String createSql) {
        this.createSql = createSql;
    }

}
