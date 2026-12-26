package com.site0.walnut.ext.sys.wnode.schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个数据库的标准 schema 描述对象（契约里的 {@code definition}）。
 *
 * <p>
 * 可用 {@code Json.toJson(definition, JsonFormat.compact())} 读；写到
 * {@code ~/.dao/schema-cache/<name>.schema.json} 时另有规范 JSON 要求，见
 * {@code WNodeSchemaJson}。
 * </p>
 */
public class WNodeSchemaDefinition {

    private String defaultCharset;

    private String defaultCollation;

    private String defaultEngine;

    private List<WNodeTableSchema> tables;

    private List<WNodeViewSchema> views;

    public WNodeSchemaDefinition() {
        this.tables = new ArrayList<>();
        this.views = new ArrayList<>();
    }

    public String getDefaultCharset() {
        return defaultCharset;
    }

    public void setDefaultCharset(String defaultCharset) {
        this.defaultCharset = defaultCharset;
    }

    public String getDefaultCollation() {
        return defaultCollation;
    }

    public void setDefaultCollation(String defaultCollation) {
        this.defaultCollation = defaultCollation;
    }

    public String getDefaultEngine() {
        return defaultEngine;
    }

    public void setDefaultEngine(String defaultEngine) {
        this.defaultEngine = defaultEngine;
    }

    public List<WNodeTableSchema> getTables() {
        return tables;
    }

    public void setTables(List<WNodeTableSchema> tables) {
        this.tables = tables;
    }

    public List<WNodeViewSchema> getViews() {
        return views;
    }

    public void setViews(List<WNodeViewSchema> views) {
        this.views = views;
    }

}
