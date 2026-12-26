package com.site0.walnut.ext.sys.wnode.schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个基础表的 schema 描述对象。
 *
 * <p>
 * {@code engine/charset/collation} 与数据库默认值相同（或该数据库没有该概念）时为
 * {@code null}，序列化时省略。
 * </p>
 */
public class WNodeTableSchema {

    private String name;

    private String engine;

    private String charset;

    private String collation;

    private List<WNodeColumnSchema> columns;

    private List<WNodeIndexSchema> indexes;

    private List<WNodeForeignKeySchema> foreignKeys;

    public WNodeTableSchema() {
        this.columns = new ArrayList<>();
        this.indexes = new ArrayList<>();
        this.foreignKeys = new ArrayList<>();
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEngine() {
        return engine;
    }

    public void setEngine(String engine) {
        this.engine = engine;
    }

    public String getCharset() {
        return charset;
    }

    public void setCharset(String charset) {
        this.charset = charset;
    }

    public String getCollation() {
        return collation;
    }

    public void setCollation(String collation) {
        this.collation = collation;
    }

    public List<WNodeColumnSchema> getColumns() {
        return columns;
    }

    public void setColumns(List<WNodeColumnSchema> columns) {
        this.columns = columns;
    }

    public List<WNodeIndexSchema> getIndexes() {
        return indexes;
    }

    public void setIndexes(List<WNodeIndexSchema> indexes) {
        this.indexes = indexes;
    }

    public List<WNodeForeignKeySchema> getForeignKeys() {
        return foreignKeys;
    }

    public void setForeignKeys(List<WNodeForeignKeySchema> foreignKeys) {
        this.foreignKeys = foreignKeys;
    }

}
