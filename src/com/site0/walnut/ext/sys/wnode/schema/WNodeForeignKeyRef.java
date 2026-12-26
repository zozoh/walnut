package com.site0.walnut.ext.sys.wnode.schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 外键引用的目标表和列。
 */
public class WNodeForeignKeyRef {

    private String table;

    private List<String> columns;

    public WNodeForeignKeyRef() {
        this.columns = new ArrayList<>();
    }

    public String getTable() {
        return table;
    }

    public void setTable(String table) {
        this.table = table;
    }

    public List<String> getColumns() {
        return columns;
    }

    public void setColumns(List<String> columns) {
        this.columns = columns;
    }

}
