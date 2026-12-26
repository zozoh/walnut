package com.site0.walnut.ext.sys.wnode.schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个索引的 schema 描述对象；主键的 {@code name} 为 {@code PRIMARY}。
 */
public class WNodeIndexSchema {

    private String name;

    private boolean unique;

    private List<String> columns;

    public WNodeIndexSchema() {
        this.columns = new ArrayList<>();
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isUnique() {
        return unique;
    }

    public void setUnique(boolean unique) {
        this.unique = unique;
    }

    public List<String> getColumns() {
        return columns;
    }

    public void setColumns(List<String> columns) {
        this.columns = columns;
    }

}
