package com.site0.walnut.ext.sys.wnode;

import java.util.List;

import org.nutz.web.WebException;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.sys.wnode.bean.WNodeDaoInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaDaoInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaInfo;

/**
 * 1.2 契约的 schema 描述对象：读取与重算。
 *
 * <p>
 * 每个 DAO 对应 {@code ~/.dao/schema-cache/<name>.schema.json}，其内容就是契约里的
 * {@code definition}（规范 JSON：UTF-8 无 BOM、对象键按 UTF-8 字节序、数组按规定排序、
 * 无多余空白/注释/末尾换行）。{@code daos[].schema} 是文件内容字节的 SHA1。
 * </p>
 *
 * <p>
 * 本类只管 schema 本身的读写与重算；域枚举、域主用户、HTTP 鉴权不在本类。
 * </p>
 *
 * <p>
 * TODO 目前是接口骨架，业务逻辑尚未实现（方法会抛 {@code e.wnode.not_implemented}）。
 * </p>
 */
public class WNodeSchemaService {

    protected final WnServiceHolder services;

    public WNodeSchemaService(WnServiceHolder services) {
        this.services = services;
    }

    /**
     * 按给定域清单读取或重算 schema，返回 {@code /wnode/v1/schema} 的 data POJO。
     *
     * <p>
     * {@code reloadSchema=false}：只读 {@code ~/.dao/schema-cache/<dao>.schema.json}
     * 已有对象，不连库；没有 schema 缓存对象的 DAO 不列出。
     * </p>
     *
     * <p>
     * {@code reloadSchema=true}：按 DAO 连库重算并写新对象；成功项
     * {@code {name, ok:true, type, database, history, schema, tables, views, glanceAt, definition}}；
     * 失败项只带 {@code {name, ok:false, errCode, msg}}，例如
     * {@code e.wnode.schema.dao_failed}。失败保留旧对象（没有旧对象就不写）。
     * </p>
     *
     * @param domainNames
     *            要查看的域名（调用方已校验；按传入顺序返回）
     * @param reloadSchema
     *            是否连库重算
     * @return /wnode/v1/schema 的 data
     */
    public WNodeSchemaInfo schema(List<String> domainNames, boolean reloadSchema) {
        throw __notYet("schema");
    }

    /**
     * 重算一个域的全部 DAO（{@code /info?reload-schema=true} 用）。
     *
     * <p>
     * 与 {@link #schema(List, boolean)} 的 {@code daos[]} 同形，返回每个 DAO 的结果，成功项带
     * {@code definition}，失败项只带 {@code name/ok/errCode/msg}。失败项保留旧缓存对象。
     * </p>
     *
     * @param domain
     *            域名
     * @return 按 DAO 名列出的刷新结果 POJO
     */
    public List<WNodeSchemaDaoInfo> refreshDomain(String domain) {
        throw __notYet("refreshDomain");
    }

    /**
     * 读取一个域已有的 schema 缓存摘要，供 {@code /info} 默认路径使用，不连库。
     *
     * <p>
     * 只列「已经有 schema 缓存对象」的 DAO；每项含
     * {@code name, type, database, history, schema, tables, views, glanceAt}，不含
     * {@code definition}，也不含 {@code ok}。
     * </p>
     *
     * @param domain
     *            域名
     * @return DAO 摘要 POJO 列表
     */
    public List<WNodeDaoInfo> summariesOf(String domain) {
        throw __notYet("summariesOf");
    }

    /**
     * 列出一个域 {@code ~/.dao/} 下的 DAO 名（来自 {@code <name>.dao.json}）。
     *
     * @param domain
     *            域名
     * @return DAO 名列表
     */
    public List<String> listDaoNames(String domain) {
        throw __notYet("listDaoNames");
    }

    protected WebException __notYet(String method) {
        return Er.create("e.wnode.not_implemented", "WNodeSchemaService." + method);
    }

}
