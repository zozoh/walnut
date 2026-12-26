package com.site0.walnut;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.sys.wnode.WNodeDomainInfoService;
import com.site0.walnut.ext.sys.wnode.WNodeInitService;
import com.site0.walnut.ext.sys.wnode.WNodeNames;
import com.site0.walnut.ext.sys.wnode.WNodeSchemaService;
import com.site0.walnut.ext.sys.wnode.WNodeTime;

/**
 * Walnut 节点侧 1.2 agent-walnut 契约的服务门面（实现指导见 wn-cloud 的 1.3 wnode）。
 *
 * <p>
 * 四个接口函数 {@link #ping()}, {@link #info(String, boolean, boolean)},
 * {@link #schema()}, {@link #init(java.util.List)} 返回的都是契约里的 {@code data}
 * 对象，不是带 {@code ok} 的 AjaxReturn 信封。信封（以及令牌、来源、配置的检查）
 * 由 HTTP 控制器负责；{@code wnode} 命令负责控制台侧的角色检查。
 * </p>
 *
 * <p>
 * 这个服务类很轻，每次使用直接 new 即可。
 * </p>
 *
 * <pre>
 * WNodeService
 * |-- schemas  WNodeSchemaService     schema 的读取与重算
 * |-- inits    WNodeInitService       以域主用户身份执行 app init
 * |-- domains  WNodeDomainInfoService 域、域主用户、domain.version.json、check-domain
 * </pre>
 */
public class WNodeService {

    public static final String PROTOCOL_INFO = "WN-NODE-INFO/1";

    public static final String PROTOCOL_SCHEMA = "WN-NODE-SCHEMA/1";

    private WnServiceHolder services;

    private WNodeSchemaService schemas;

    private WNodeInitService inits;

    private WNodeDomainInfoService domains;

    public WNodeService(WnServiceHolder services) {
        this.services = services;
        this.schemas = new WNodeSchemaService(services);
        this.inits = new WNodeInitService(services);
        this.domains = new WNodeDomainInfoService(services, schemas);
    }

    /**
     * 探活。<code>/wnode/v1/ping</code> 与 <code>wnode @ping</code> 的 data。
     *
     * <p>
     * 不检查令牌、来源或 {@code wnode-enabled}；只有控制器才做这些检查。
     * </p>
     *
     * @return {@code {serverTime, walnut: {version, alias}}}
     */
    public NutMap ping() {
        NutMap walnut = new NutMap();
        walnut.put("version", WnVersion.get());
        walnut.put("alias", WnVersion.alias());

        NutMap data = new NutMap();
        data.put("serverTime", WNodeTime.serverTime());
        data.put("walnut", walnut);
        return data;
    }

    /**
     * 同 {@link #info(String, boolean, boolean)}，两个开关都取默认值 {@code false}。
     *
     * @param domain
     *            域名
     * @return /wnode/v1/info 的 data
     */
    public NutMap info(String domain) {
        return this.info(domain, false, false);
    }

    /**
     * 查看域信息。<code>/wnode/v1/info</code> 与 <code>wnode @info</code> 的 data。
     *
     * <p>
     * {@code reloadSchema=true} 时先按 DAO 重算该域的 schema（成功写新对象，失败保留旧对象），
     * 再组装摘要；{@code reloadSchema=false} 时不连库，只读已有 schema 缓存。
     * {@code forceCheck=true} 时忽略 check-domain 的一小时缓存，强制重新执行检测脚本。
     * </p>
     *
     * @param domain
     *            域名，必填
     * @param reloadSchema
     *            是否重算该域 schema
     * @param forceCheck
     *            是否强制重跑 check-domain 脚本
     * @return /wnode/v1/info 的 data
     * @throws org.nutz.web.WebException
     *             缺域名或域名不合法时 {@code e.wnode.info.bad_req}；域不存在时
     *             {@code e.wnode.info.domain_not_found}
     */
    public NutMap info(String domain, boolean reloadSchema, boolean forceCheck) {
        String dmn = WNodeNames.checkDomain(domain, "e.wnode.info.bad_req");

        if (reloadSchema) {
            schemas.refreshDomain(dmn);
        }
        return domains.info(dmn, forceCheck);
    }

    /**
     * 重算全部域的 schema。<code>/wnode/v1/schema</code> 与 <code>wnode @schema</code> 的 data。
     *
     * <p>
     * 整个响应的成功只表示请求已处理；每个 DAO 的结果看 {@code domains[].daos[].ok}。
     * </p>
     *
     * @return {@code {protocol, serverTime, domains: [{name, daos: [...]}]}}
     */
    public NutMap schema() {
        List<String> names = domains.listDomains();
        return this.schema(names);
    }

    /**
     * 只重算指定的域。命令层给非全局管理员收窄范围时会用到。
     *
     * @param domainNames
     *            域名列表
     * @return {@code {protocol, serverTime, domains: [...]}}
     */
    public NutMap schema(List<String> domainNames) {
        List<String> names = new ArrayList<>();
        if (null != domainNames) {
            for (String domain : domainNames) {
                names.add(WNodeNames.checkDomain(domain, "e.wnode.schema.bad_req"));
            }
        }
        return schemas.schema(names);
    }

    /**
     * 对一个或多个域执行 <code>app init</code>。
     *
     * <p>
     * 按请求顺序逐个执行。单域返回一个 data 对象，多域返回按请求顺序排列的
     * data 数组（每项与单域 data 同形，含 {@code name}）。任一域失败即抛错，
     * 前面已经生效的域不回滚也不重放。
     * </p>
     *
     * @param domainNames
     *            域名，至少一个
     * @return 单域为 {@link NutMap}，多域为 {@code List<NutMap>}
     * @throws org.nutz.web.WebException
     *             缺域名或域名不合法时 {@code e.wnode.init.bad_req}
     */
    public Object init(String... domainNames) {
        if (null == domainNames) {
            return this.init(new ArrayList<String>());
        }
        return this.init(Arrays.asList(domainNames));
    }

    /**
     * 同 {@link #init(String...)}。
     *
     * @param domainNames
     *            域名列表，按请求顺序逐个执行
     * @return 单域为 {@link NutMap}，多域为 {@code List<NutMap>}
     */
    public Object init(List<String> domainNames) {
        List<String> names = new ArrayList<>();
        if (null != domainNames) {
            for (String domain : domainNames) {
                names.add(WNodeNames.checkDomain(domain, "e.wnode.init.bad_req"));
            }
        }
        if (names.isEmpty()) {
            throw Er.create("e.wnode.init.bad_req");
        }

        List<NutMap> results = inits.init(names);
        if (results.size() == 1) {
            return results.get(0);
        }
        return results;
    }

}
