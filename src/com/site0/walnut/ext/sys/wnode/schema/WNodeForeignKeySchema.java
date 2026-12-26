package com.site0.walnut.ext.sys.wnode.schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个外键的 schema 描述对象。
 */
public class WNodeForeignKeySchema {

    private String name;

    private List<String> columns;

    private WNodeForeignKeyRef references;

    private String onDelete;

    private String onUpdate;

    public WNodeForeignKeySchema() {
        this.columns = new ArrayList<>();
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<String> getColumns() {
        return columns;
    }

    public void setColumns(List<String> columns) {
        this.columns = columns;
    }

    public WNodeForeignKeyRef getReferences() {
        return references;
    }

    public void setReferences(WNodeForeignKeyRef references) {
        this.references = references;
    }

    public String getOnDelete() {
        return onDelete;
    }

    public void setOnDelete(String onDelete) {
        this.onDelete = onDelete;
    }

    public String getOnUpdate() {
        return onUpdate;
    }

    public void setOnUpdate(String onUpdate) {
        this.onUpdate = onUpdate;
    }

}
