package com.site0.walnut.ext.sys.wnode;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.sql.DataSource;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.ext.sys.sql.WnDaoAuth;
import com.site0.walnut.ext.sys.sql.WnDataSource;
import com.site0.walnut.ext.sys.wnode.bean.WNodeDaoInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaDaoInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaDomainInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaInfo;
import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaDefinition;
import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaJson;
import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaProvider;
import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaProviders;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.Ws;
import com.site0.walnut.util.Wsum;

/**
 * 1.2 契约的 schema 描述对象：读取与重算。
 *
 * <p>
 * 每个 DAO 对应 {@code ~/.dao/schema-cache/<name>.schema.json}，其内容就是契约里的
 * {@code definition}（规范 JSON：UTF-8 无 BOM、对象键按 UTF-8 字节序、数组按规定排序、
 * 无多余空白/注释/末尾换行）。{@code daos[].schema} 是文件内容字节的 SHA1。
 * 缓存对象的 {@code expi} 是生成时间后 2 小时；过期对象视为不存在。
 * </p>
 *
 * <p>
 * 本类只管 schema 本身的读写与重算；域枚举、域主用户、HTTP 鉴权不在本类。
 * </p>
 */
public class WNodeSchemaService {

    private static final String DAO_SUFFIX = ".dao.json";

    private static final String CACHE_DIR = ".dao/schema-cache/";

    /**
     * schema 缓存对象的最长存活时间；写入缓存时把对象的 {@code expi} 设为生成时间加这个值。
     */
    public static final long CACHE_TTL_MS = 2L * 60L * 60L * 1000L;

    protected final WnServiceHolder services;

    public WNodeSchemaService(WnServiceHolder services) {
        this.services = services;
    }

    /**
     * 按给定域清单读取或重算 schema，返回 {@code /wnode/v1/schema} 的 data POJO。
     *
     * <p>
     * {@code reloadSchema=false}：只读 {@code ~/.dao/schema-cache/<dao>.schema.json}
     * 已有且未过期的对象，不连库；没有可用 schema 缓存对象的 DAO 不列出。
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
        WnIo io = services.getIo();
        return WNodeIo.noSecurity(io, () -> __schema(io, domainNames, reloadSchema));
    }

    private WNodeSchemaInfo __schema(WnIo io, List<String> domainNames, boolean reloadSchema) {
        WNodeSchemaInfo data = new WNodeSchemaInfo();
        data.setProtocol(WNodeService.PROTOCOL_SCHEMA);
        data.setServerTime(WNodeTime.serverTime());

        List<WNodeSchemaDomainInfo> domains = new ArrayList<>();
        for (String domain : domainNames) {
            String home = __homePath(domain);
            List<WNodeSchemaDaoInfo> daos;
            if (reloadSchema) {
                daos = __refreshDomain(io, home, domain);
            }
            else {
                daos = __readCachedDaos(io, home);
            }
            domains.add(new WNodeSchemaDomainInfo(domain, daos));
        }
        data.setDomains(domains);
        return data;
    }

    /**
     * 强制重算一个域的全部 DAO。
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
        WnIo io = services.getIo();
        return WNodeIo.noSecurity(io, () -> __refreshDomain(io, __homePath(domain), domain));
    }

    private List<WNodeSchemaDaoInfo> __refreshDomain(WnIo io, String home, String domain) {
        List<String> names = __listDaoNames(io, home);
        List<WNodeSchemaDaoInfo> list = new ArrayList<>();
        for (String name : names) {
            list.add(__refreshDao(io, home, name));
        }
        return list;
    }

    private WNodeSchemaDaoInfo __refreshDao(WnIo io, String home, String name) {
        try {
            WnDaoAuth daoAuth = __loadDaoAuth(io, home, name);
            String url = daoAuth.getUrl();
            WNodeSchemaProvider provider = WNodeSchemaProviders.of(url);
            DataSource ds = WnDataSource.getDataSource(daoAuth);
            WNodeSchemaDefinition definition;
            try (Connection conn = ds.getConnection()) {
                definition = provider.load(conn);
            }

            String json = WNodeSchemaJson.canonicalJson(definition);
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            // 在写对象之前先验证字节与规范文本一致（也保证失败时不动旧缓存）
            if (!json.equals(new String(bytes, StandardCharsets.UTF_8))) {
                throw Er.create("e.wnode.schema.dao_failed", "invalid canonical json charset");
            }

            String cachePath = home + CACHE_DIR + name + ".schema.json";
            WnObj oFresh = WNodeIo.saveText(io, cachePath, json, CACHE_TTL_MS);

            WNodeSchemaDaoInfo info = new WNodeSchemaDaoInfo();
            info.setName(name);
            info.setOk(true);
            info.setType(WNodeSchemaProviders.typeOf(url));
            info.setDatabase(WNodeSchemaProviders.databaseOf(url));
            info.setHistory(daoAuth.getHistory());
            info.setSchema(Wsum.sha1AsString(bytes));
            info.setTables(definition.getTables().size());
            info.setViews(definition.getViews().size());
            info.setGlanceAt(WNodeTime.utc(oFresh.lastModified()));
            info.setDefinition(definition);
            return info;
        }
        catch (Exception e) {
            WNodeSchemaDaoInfo fail = new WNodeSchemaDaoInfo();
            fail.setName(name);
            fail.setOk(false);
            fail.setErrCode("e.wnode.schema.dao_failed");
            String msg = e.getMessage();
            if (Ws.isBlank(msg)) {
                msg = e.getClass().getSimpleName();
            }
            fail.setMsg(msg);
            return fail;
        }
    }

    /**
     * 读取一个域的数据源摘要，供 {@code /info} 默认路径使用。
     *
     * <p>
     * 按 {@code ~/.dao/*.dao.json} 列出域定义的全部 DAO；每项含
     * {@code name, type, database, history}。有未过期的 schema 缓存时，直接使用并填入
     * {@code schema, tables, views, glanceAt}；没有缓存或缓存已过期时，先按 DAO 连库生成
     * schema 再填这些字段。生成失败时这些字段缺省（计数为 0）。每项不含
     * {@code definition}，也不含 {@code ok}。
     * </p>
     *
     * @param domain
     *            域名
     * @return DAO 摘要 POJO 列表
     */
    public List<WNodeDaoInfo> summariesOf(String domain) {
        return this.summariesOf(domain, false);
    }

    /**
     * 同 {@link #summariesOf(String)}；{@code reloadSchema=true} 时本次强制重算全部 DAO。
     */
    public List<WNodeDaoInfo> summariesOf(String domain, boolean reloadSchema) {
        WnIo io = services.getIo();
        return WNodeIo.noSecurity(io, () -> __summariesOf(io, domain, reloadSchema));
    }

    private List<WNodeDaoInfo> __summariesOf(WnIo io, String domain, boolean reloadSchema) {
        String home = __homePath(domain);
        List<String> names = __listDaoNames(io, home);
        List<WNodeDaoInfo> list = new ArrayList<>();
        for (String name : names) {
            WnDaoAuth daoAuth = __loadDaoAuth(io, home, name);
            String url = daoAuth.getUrl();
            WNodeDaoInfo summary = new WNodeDaoInfo();
            summary.setName(name);
            summary.setType(WNodeSchemaProviders.typeOf(url));
            summary.setDatabase(WNodeSchemaProviders.databaseOf(url));
            summary.setHistory(daoAuth.getHistory());

            String cachePath = home + CACHE_DIR + name + ".schema.json";
            WnObj oCache = io.fetch(null, cachePath);
            boolean valid = !reloadSchema && __isCacheValid(io, oCache);
            if (reloadSchema) {
                WNodeSchemaDaoInfo refreshed = __refreshDao(io, home, name);
                oCache = io.fetch(null, cachePath);
                // 强制重算失败时不能把仍然有效的旧缓存当作本次重算结果。
                valid = null != refreshed && refreshed.isOk() && __isCacheValid(io, oCache);
            }
            else if (!valid) {
                __refreshDao(io, home, name);
                oCache = io.fetch(null, cachePath);
                valid = __isCacheValid(io, oCache);
            }
            if (valid) {
                WNodeSchemaDefinition definition = io.readJson(oCache,
                                                                WNodeSchemaDefinition.class);
                summary.setSchema(Wsum.sha1AsString(io.readBytes(oCache)));
                summary.setTables(null == definition || null == definition.getTables()
                        ? 0
                        : definition.getTables().size());
                summary.setViews(null == definition || null == definition.getViews()
                        ? 0
                        : definition.getViews().size());
                summary.setGlanceAt(WNodeTime.utc(oCache.lastModified()));
            }
            list.add(summary);
        }
        return list;
    }

    private List<WNodeSchemaDaoInfo> __readCachedDaos(WnIo io, String home) {
        List<String> names = __listDaoNames(io, home);
        List<WNodeSchemaDaoInfo> list = new ArrayList<>();
        for (String name : names) {
            String cachePath = home + CACHE_DIR + name + ".schema.json";
            WnObj oCache = io.fetch(null, cachePath);
            if (null == oCache || !__isCacheValid(io, oCache)) {
                continue;
            }
            WNodeSchemaDefinition definition = io.readJson(oCache, WNodeSchemaDefinition.class);
            WnDaoAuth daoAuth = __loadDaoAuth(io, home, name);
            String url = daoAuth.getUrl();

            WNodeSchemaDaoInfo info = new WNodeSchemaDaoInfo();
            info.setName(name);
            info.setOk(true);
            info.setType(WNodeSchemaProviders.typeOf(url));
            info.setDatabase(WNodeSchemaProviders.databaseOf(url));
            info.setHistory(daoAuth.getHistory());
            info.setSchema(Wsum.sha1AsString(io.readBytes(oCache)));
            info.setTables(null == definition.getTables() ? 0 : definition.getTables().size());
            info.setViews(null == definition.getViews() ? 0 : definition.getViews().size());
            info.setGlanceAt(WNodeTime.utc(oCache.lastModified()));
            info.setDefinition(definition);
            list.add(info);
        }
        return list;
    }

    /**
     * 缓存对象只有在 {@code expi} 未到时才可用；旧版本没写 {@code expi} 的缓存，按生成时间
     * 补一份（{@code lm + 2h}），超过两小时同样视为不存在。
     */
    private boolean __isCacheValid(WnIo io, WnObj oCache) {
        if (null == oCache) {
            return false;
        }
        long now = Wn.now();
        long expi = oCache.expireTime();
        if (expi > 0) {
            return expi > now;
        }
        long lm = oCache.lastModified();
        if (lm <= 0) {
            return false;
        }
        expi = lm + CACHE_TTL_MS;
        if (expi <= now) {
            return false;
        }
        io.setBy(oCache.id(), "expi", expi, true);
        return true;
    }

    /**
     * 列出一个域 {@code ~/.dao/} 下的 DAO 名（来自 {@code <name>.dao.json}）。
     *
     * @param domain
     *            域名
     * @return DAO 名列表
     */
    public List<String> listDaoNames(String domain) {
        WnIo io = services.getIo();
        return WNodeIo.noSecurity(io, () -> __listDaoNames(io, __homePath(domain)));
    }

    private List<String> __listDaoNames(WnIo io, String home) {
        WnObj oDaoHome = io.fetch(null, home + ".dao/");
        if (null == oDaoHome) {
            return new ArrayList<>();
        }
        List<WnObj> children = io.getChildren(oDaoHome, null);
        List<String> names = new ArrayList<>();
        if (null != children) {
            for (WnObj child : children) {
                if (!child.isFILE()) {
                    continue;
                }
                String nm = child.name();
                if (nm.length() > DAO_SUFFIX.length() && nm.endsWith(DAO_SUFFIX)) {
                    names.add(nm.substring(0, nm.length() - DAO_SUFFIX.length()));
                }
            }
        }
        Collections.sort(names);
        return names;
    }

    private WnDaoAuth __loadDaoAuth(WnIo io, String home, String name) {
        String path = home + ".dao/" + name + ".dao.json";
        WnObj oDao = io.fetch(null, path);
        if (null == oDao) {
            throw Er.create("e.wnode.schema.dao_failed", "missing dao config: " + name);
        }
        WnDaoAuth daoAuth = io.readJson(oDao, WnDaoAuth.class);
        if (null == daoAuth || Ws.isBlank(daoAuth.getUrl())) {
            throw Er.create("e.wnode.schema.dao_failed", "invalid dao config: " + name);
        }
        return daoAuth;
    }

    private String __homePath(String domain) {
        WnUser owner = services.getLoginApi().getUser(domain);
        String path = null == owner ? null : owner.getHomePath();
        if (Ws.isBlank(path)) {
            path = "/home/" + domain;
        }
        if (!path.endsWith("/")) {
            path += "/";
        }
        return path;
    }

}
