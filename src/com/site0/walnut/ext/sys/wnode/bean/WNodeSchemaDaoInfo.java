package com.site0.walnut.ext.sys.wnode.bean;

import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaDefinition;

/**
 * {@code /wnode/v1/schema} 的 {@code data.domains[].daos[]} 项。
 *
 * <p>
 * 成功项带 {@code type/database/history/schema/tables/views/glanceAt/definition}；
 * 失败项只带 {@code name/ok/errCode/msg}。其余字段为 {@code null} 时由 JSON 序列化的
 * {@code ignoreNull} 规则省略。
 * </p>
 */
public class WNodeSchemaDaoInfo {

    private String name;

    private boolean ok;

    private String type;

    private String database;

    private String history;

    private String schema;

    private Integer tables;

    private Integer views;

    private String glanceAt;

    private WNodeSchemaDefinition definition;

    private String errCode;

    private String msg;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isOk() {
        return ok;
    }

    public void setOk(boolean ok) {
        this.ok = ok;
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

    public Integer getTables() {
        return tables;
    }

    public void setTables(Integer tables) {
        this.tables = tables;
    }

    public Integer getViews() {
        return views;
    }

    public void setViews(Integer views) {
        this.views = views;
    }

    public String getGlanceAt() {
        return glanceAt;
    }

    public void setGlanceAt(String glanceAt) {
        this.glanceAt = glanceAt;
    }

    public WNodeSchemaDefinition getDefinition() {
        return definition;
    }

    public void setDefinition(WNodeSchemaDefinition definition) {
        this.definition = definition;
    }

    public String getErrCode() {
        return errCode;
    }

    public void setErrCode(String errCode) {
        this.errCode = errCode;
    }

    public String getMsg() {
        return msg;
    }

    public void setMsg(String msg) {
        this.msg = msg;
    }

}
