package com.site0.walnut.ext.sys.wnode.schema;

import org.nutz.json.JsonField;

/**
 * 一个列的 schema 描述对象。
 *
 * <p>
 * 可选字段为 {@code null} 时在规范 JSON 中省略：{@code notNull} 仅在 {@code TRUE}
 * 时输出；{@code default} 为 {@code null} 时省略；{@code charset/collation/extra}
 * 为空时省略。
 * </p>
 */
public class WNodeColumnSchema {

    private String name;

    /**
     * 完整列类型，含长度/精度、unsigned、enum(...) 等修饰。
     */
    private String type;

    /**
     * 是否 NOT NULL；{@code null} 与 {@code false} 等价，规范 JSON 不输出。
     */
    private Boolean notNull;

    /**
     * 默认值的 SQL 文本（含引号等），没有默认值时为 {@code null}。
     */
    @JsonField("default")
    private String defaultValue;

    private String charset;

    private String collation;

    /**
     * MySQL 的 EXTRA 原文，如 {@code auto_increment}。
     */
    private String extra;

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

    public Boolean getNotNull() {
        return notNull;
    }

    public void setNotNull(Boolean notNull) {
        this.notNull = notNull;
    }

    public String getDefaultValue() {
        return defaultValue;
    }

    public void setDefaultValue(String defaultValue) {
        this.defaultValue = defaultValue;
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

    public String getExtra() {
        return extra;
    }

    public void setExtra(String extra) {
        this.extra = extra;
    }

}
