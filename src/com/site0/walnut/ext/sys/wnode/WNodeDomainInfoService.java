package com.site0.walnut.ext.sys.wnode;

import java.util.List;

import org.nutz.lang.util.NutMap;
import org.nutz.web.WebException;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.login.usr.WnUser;

/**
 * 域信息（{@code /wnode/v1/info}）相关的获取逻辑：域与域主用户、
 * {@code ~/.domain/domain.version.json}、{@code check-domain} 脚本。
 *
 * <p>
 * 本类不负责 HTTP 鉴权，也不负责 schema 的重算算法（交给 {@link WNodeSchemaService}）。
 * </p>
 *
 * <p>
 * TODO 目前是接口骨架，业务逻辑尚未实现（方法会抛 {@code e.wnode.not_implemented}）。
 * </p>
 */
public class WNodeDomainInfoService {

    protected final WnServiceHolder services;

    protected final WNodeSchemaService schemas;

    public WNodeDomainInfoService(WnServiceHolder services, WNodeSchemaService schemas) {
        this.services = services;
        this.schemas = schemas;
    }

    /**
     * 列出节点上全部域名，供 {@code /schema} 全量重算使用。
     *
     * <p>
     * TODO 待确认：候选实现是列 {@code /home} 下的目录名（一个用户就是一个域），还是走用户表。
     * 需要排除哪些系统用户也要定。
     * </p>
     *
     * @return 全部域名
     */
    public List<String> listDomains() {
        throw __notYet("listDomains");
    }

    /**
     * 取域主用户：约定为与域名同名的系统用户（参见 {@code WnLoginSite.isDomainOwner}）。
     *
     * @param domain
     *            域名
     * @return 域主用户
     * @throws org.nutz.web.WebException
     *             域不存在时 {@code e.wnode.info.domain_not_found}
     */
    public WnUser checkOwner(String domain) {
        throw __notYet("checkOwner");
    }

    /**
     * 组装 {@code /wnode/v1/info} 的 data（schema 摘要不在这里重算，默认读缓存；
     * 需要重算时由 {@code WNodeService.info} 先调 {@link WNodeSchemaService#refreshDomain(String)}）。
     *
     * <p>
     * 字段：protocol, serverTime, walnut, name, version, layout-fingerprint, init-at,
     * owner, daos, check-domain。
     * </p>
     *
     * @param domain
     *            域名（调用方已校验）
     * @param forceCheck
     *            是否强制重跑 check-domain 脚本
     * @return /wnode/v1/info 的 data
     */
    public NutMap info(String domain, boolean forceCheck) {
        throw __notYet("info");
    }

    /**
     * 读取 {@code ~/.domain/domain.version.json}（含对象 {@code lm} 作为 {@code init-at}）。
     *
     * @param domain
     *            域名
     * @return {@code {name, version, layout-fingerprint, init-at}}
     */
    public NutMap versionOf(String domain) {
        throw __notYet("versionOf");
    }

    /**
     * 取 {@code check-domain} 的结果：默认 {@code ~/jsbin/check-domain.js}，
     * 结果缓存在 {@code ~/.domain/check-domain.result.json}，从该对象的 {@code lm} 起 1 小时内有效。
     *
     * <p>
     * 缓存缺失/过期/为空或 {@code forceCheck=true} 时重新执行脚本并写回；执行失败或输出不是
     * JSON 对象时为 {@code null}。
     * </p>
     *
     * <p>
     * TODO 待确认：脚本用什么执行（当前假设命令 {@code jsc}）、是否有入参/超时、
     * 执行失败时是否也要写回缓存对象。
     * </p>
     *
     * @param domain
     *            域名
     * @param forceCheck
     *            是否忽略缓存强制执行
     * @return JSON 对象，或 {@code null}
     */
    public Object checkDomain(String domain, boolean forceCheck) {
        throw __notYet("checkDomain");
    }

    protected WebException __notYet(String method) {
        return Er.create("e.wnode.not_implemented", "WNodeDomainInfoService." + method);
    }

}
