package com.site0.walnut.ext.sys.wnode.schema;

import com.site0.walnut.api.err.Er;

/**
 * 标准 schema 描述对象的规范 JSON 与摘要。
 *
 * <p>
 * 规范 JSON：UTF-8 无 BOM；对象键按 UTF-8 字节序；数组按契约规定排序；无多余空白、
 * 注释或末尾换行。可选字段为空时省略：{@code notNull=false}、{@code default=null}、
 * {@code charset/collation/extra} 为空、表默认值与数据库默认值相同。
 * </p>
 *
 * <p>
 * 约定：空数组照常输出（{@code indexes/foreignKeys/views/tables} 没有时为空数组）；
 * 索引的 {@code unique:false} 和 {@code columns} 照常输出；外键的
 * {@code onDelete/onUpdate} 总是输出。
 * </p>
 *
 * <p>
 * TODO 目前是接口骨架，规范化和摘要尚未实现（会抛 {@code e.wnode.not_implemented}）。
 * </p>
 */
public final class WNodeSchemaJson {

    /**
     * @param definition
     *            标准 schema 描述对象
     * @return 规范 JSON 文本（不含末尾换行）
     */
    public static String canonicalJson(WNodeSchemaDefinition definition) {
        throw __notYet("canonicalJson");
    }

    /**
     * @param definition
     *            标准 schema 描述对象
     * @return 规范 JSON 的 UTF-8 字节
     */
    public static byte[] canonicalBytes(WNodeSchemaDefinition definition) {
        throw __notYet("canonicalBytes");
    }

    /**
     * @param definition
     *            标准 schema 描述对象
     * @return 规范 JSON 字节的 SHA1（小写十六进制）
     */
    public static String sha1(WNodeSchemaDefinition definition) {
        throw __notYet("sha1");
    }

    /**
     * @param bytes
     *            文件内容字节
     * @return SHA1（小写十六进制）
     */
    public static String sha1(byte[] bytes) {
        throw __notYet("sha1");
    }

    private static RuntimeException __notYet(String method) {
        return Er.create("e.wnode.not_implemented", "WNodeSchemaJson." + method);
    }

    private WNodeSchemaJson() {}

}
