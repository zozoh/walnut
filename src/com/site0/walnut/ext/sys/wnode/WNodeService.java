package com.site0.walnut.ext.sys.wnode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInitInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodePingInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeWalnutInfo;
import com.site0.walnut.WnVersion;

/**
 * Walnut 节点侧 1.2 agent-walnut 契约的服务门面（实现指导见 wn-cloud 的 1.3 wnode）。
 *
 * <p>
 * 四个接口函数 {@link #ping()}, {@link #info(String, boolean, boolean)},
 * {@link #schema(List, boolean)}, {@link #init(List)} 返回的是强类型 POJO（契约的
 * {@code data} 对象），不是带 {@code ok} 的 AjaxReturn 信封，也不是临时拼的 NutMap。
 * 信封（以及令牌、来源、配置的检查）由 HTTP 控制器负责；{@code wnode} 命令负责控制台侧
 * 的角色检查。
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

    private final WnServiceHolder services;

    private final WNodeSchemaService schemas;

    private final WNodeInitService inits;

    private final WNodeDomainInfoService domains;

    public WNodeService(WnServiceHolder services) {
        this.services = services;
        this.schemas = new WNodeSchemaService(services);
        this.domains = new WNodeDomainInfoService(services, schemas);
        this.inits = new WNodeInitService(services, domains);
    }

    /**
     * 探活。<code>/wnode/v1/ping</code> 与 <code>wnode @ping</code> 的 data。
     *
     * <p>
     * 不检查令牌、来源或 {@code wnode-enabled}；只有控制器才做这些检查。
     * </p>
     *
     * @return 探活 POJO
     */
    public WNodePingInfo ping() {
        WNodeWalnutInfo walnut = new WNodeWalnutInfo(WnVersion.get(), WnVersion.alias());
        return new WNodePingInfo(WNodeTime.serverTime(), walnut);
    }

    /**
     * 同 {@link #info(String, boolean, boolean)}，两个开关都取默认值 {@code false}。
     */
    public WNodeInfo info(String domain) {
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
     * @return 域信息 POJO
     */
    public WNodeInfo info(String domain, boolean reloadSchema, boolean forceCheck) {
        String dmn = WNodeNames.checkDomain(domain, "e.wnode.info.bad_req");

        if (reloadSchema) {
            schemas.refreshDomain(dmn);
        }
        return domains.info(dmn, forceCheck);
    }

    /**
     * 查看一个域的 schema。<code>/wnode/v1/schema</code> 的 data。
     *
     * @param domain
     *            域名
     * @param reloadSchema
     *            {@code false} 只读已有 schema 缓存；{@code true} 连库重算
     * @return /wnode/v1/schema 的 data POJO
     */
    public WNodeSchemaInfo schema(String domain, boolean reloadSchema) {
        return this.schema(Arrays.asList(domain), reloadSchema);
    }

    /**
     * 查看一组域的 schema（{@code wnode <domain>... @schema} 用）。
     *
     * <p>
     * 域清单必须由调用者明确指明，服务不做全域枚举，也不缓存域清单。整个响应的成功只表示
     * 请求已处理；每个 DAO 的结果看 {@code domains[].daos[].ok}。
     * </p>
     *
     * @param domainNames
     *            域名列表，至少一个
     * @param reloadSchema
     *            {@code false} 只读缓存；{@code true} 连库重算
     * @return /wnode/v1/schema 的 data POJO
     */
    public WNodeSchemaInfo schema(List<String> domainNames, boolean reloadSchema) {
        List<String> names = new ArrayList<>();
        if (null != domainNames) {
            for (String domain : domainNames) {
                names.add(WNodeNames.checkDomain(domain, "e.wnode.schema.bad_req"));
            }
        }
        if (names.isEmpty()) {
            throw Er.create("e.wnode.schema.bad_req");
        }
        return schemas.schema(names, reloadSchema);
    }

    /**
     * 对一个或多个域执行 <code>app init</code>。
     *
     * <p>
     * 按请求顺序逐个执行；权限检查、锁与错误语义在服务实现里。返回与请求顺序一致的
     * 初始化结果列表（单域由外层按契约决定是否折成对象）。
     * </p>
     *
     * @param domainNames
     *            域名，至少一个
     * @return 初始化结果列表
     */
    public List<WNodeInitInfo> init(String... domainNames) {
        if (null == domainNames) {
            return this.init(new ArrayList<String>());
        }
        return this.init(Arrays.asList(domainNames));
    }

    /**
     * 同 {@link #init(String...)}。
     */
    public List<WNodeInitInfo> init(List<String> domainNames) {
        List<String> names = new ArrayList<>();
        if (null != domainNames) {
            for (String domain : domainNames) {
                names.add(WNodeNames.checkDomain(domain, "e.wnode.init.bad_req"));
            }
        }
        if (names.isEmpty()) {
            throw Er.create("e.wnode.init.bad_req");
        }
        return inits.init(names);
    }

}
