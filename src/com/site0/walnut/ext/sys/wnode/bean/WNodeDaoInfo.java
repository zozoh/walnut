package com.site0.walnut.ext.sys.wnode.bean;

/**
 * {@code /wnode/v1/info} 的 {@code daos[]} 摘要项。
 */
public class WNodeDaoInfo {

    private String name;

    private String type;

    private String database;

    private String history;

    /**
     * schema 缓存文件内容字节的 SHA1。
     */
    private String schema;

    private int tables;

    private int views;

    /**
     * 最近一次生成时间（UTC，无时区后缀）。
     */
    private String glanceAt;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getDatabase() {
        return database;
    }

    public void setDatabase(String database) {
        this.database = database;
    }

    public String getHistory() {
        return history;
    }

    public void setHistory(String history) {
        this.history = history;
    }

    public String getSchema() {
        return schema;
    }

    public void setSchema(String schema) {
        this.schema = schema;
    }

    public int getTables() {
        return tables;
    }

    public void setTables(int tables) {
        this.tables = tables;
    }

    public int getViews() {
        return views;
    }

    public void setViews(int views) {
        this.views = views;
    }

    public String getGlanceAt() {
        return glanceAt;
    }

    public void setGlanceAt(String glanceAt) {
        this.glanceAt = glanceAt;
    }

}
