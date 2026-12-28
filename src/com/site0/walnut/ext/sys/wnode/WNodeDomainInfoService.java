package com.site0.walnut.ext.sys.wnode;

import org.nutz.json.Json;
import org.nutz.lang.util.NutMap;
import org.nutz.web.ajax.AjaxReturn;

import com.site0.walnut.WnVersion;
import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInitInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeWalnutInfo;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.role.WnRoleLoader;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.Ws;

/**
 * 域信息（{@code /wnode/v1/info}）相关的获取逻辑：域与域主用户、
 * {@code ~/.domain/domain.version.json}、{@code check-domain} 脚本。
 *
 * <p>
 * 本类不负责 HTTP 鉴权，也不负责 schema 的重算算法（交给 {@link WNodeSchemaService}）。
 * </p>
 */
public class WNodeDomainInfoService {

    private static final long CHECK_TTL_MS = 60L * 60L * 1000L;

    protected final WnServiceHolder services;

    protected final WNodeSchemaService schemas;

    public WNodeDomainInfoService(WnServiceHolder services, WNodeSchemaService schemas) {
        this.services = services;
        this.schemas = schemas;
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
        WnLoginApi auth = services.getLoginApi();
        WnUser owner = auth.getUser(domain);
        if (null == owner) {
            throw Er.create("e.wnode.info.domain_not_found", domain);
        }
        return owner;
    }

    /**
     * 组装 {@code /wnode/v1/info} 的 data。schema 摘要默认使用未过期缓存，缓存缺失或过期时
     * 由 {@link WNodeSchemaService#summariesOf(String, boolean)} 补生成；{@code reloadSchema=true}
     * 时本次强制重算。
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
    public WNodeInfo info(String domain, boolean forceCheck) {
        return this.info(domain, false, forceCheck);
    }

    /**
     * 同 {@link #info(String, boolean)}，可指定是否强制重算 schema。
     */
    public WNodeInfo info(String domain, boolean reloadSchema, boolean forceCheck) {
        WnIo io = services.getIo();
        return WNodeIo.noSecurity(io, () -> __info(io, domain, reloadSchema, forceCheck));
    }

    private WNodeInfo __info(WnIo io, String domain, boolean reloadSchema, boolean forceCheck) {
        WnUser owner = checkOwner(domain);
        WNodeInitInfo ver = __versionOf(io, domain, owner);

        WNodeInfo info = new WNodeInfo();
        info.setProtocol(WNodeService.PROTOCOL_INFO);
        info.setServerTime(WNodeTime.serverTime());
        info.setWalnut(new WNodeWalnutInfo(WnVersion.get(), WnVersion.alias()));
        info.setName(domain);
        info.setVersion(ver.getVersion());
        info.setLayoutFingerprint(ver.getLayoutFingerprint());
        info.setInitAt(ver.getInitAt());

        WnRoleLoader rl = services.getLoginApi().roleLoader(null);
        info.setOwner(owner.toBean(rl));
        info.setDaos(schemas.summariesOf(domain, reloadSchema));
        info.setCheckDomain(this.checkDomain(domain, forceCheck));
        return info;
    }

    /**
     * 读取 {@code ~/.domain/domain.version.json}（含对象 {@code lm} 作为 {@code init-at}）。
     *
     * @param domain
     *            域名
     * @return 版本留痕 POJO
     */
    public WNodeInitInfo versionOf(String domain) {
        WnIo io = services.getIo();
        return WNodeIo.noSecurity(io, () -> __versionOf(io, domain, checkOwner(domain)));
    }

    private WNodeInitInfo __versionOf(WnIo io, String domain, WnUser owner) {
        String aph = __homePath(owner) + ".domain/domain.version.json";
        WnObj oVer = io.fetch(null, aph);
        if (null == oVer) {
            return new WNodeInitInfo(domain, null, null, null);
        }
        NutMap bean = io.readJson(oVer, NutMap.class);
        String version = null == bean ? null : bean.getString("version");
        String fp = null == bean ? null : bean.getString("layout-fingerprint");
        String initAt = WNodeTime.utc(oVer.lastModified());
        return new WNodeInitInfo(domain, version, fp, initAt);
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
     * 由域主用户身份执行 {@code jsc} 跑脚本（无入参）；stdout 必须是一整个 AjaxReturn
     * JSON 对象。执行失败或 stdout 不是 JSON 对象 / 不是 AjaxReturn 时为 {@code null}。
     * </p>
     *
     * @param domain
     *            域名
     * @param forceCheck
     *            是否忽略缓存强制执行
     * @return AjaxReturn，或 {@code null}
     */
    public AjaxReturn checkDomain(String domain, boolean forceCheck) {
        WnIo io = services.getIo();
        return WNodeIo.noSecurity(io, () -> __checkDomain(io, domain, forceCheck));
    }

    private AjaxReturn __checkDomain(WnIo io, String domain, boolean forceCheck) {
        WnUser owner = checkOwner(domain);
        String home = __homePath(owner);
        String scriptPath = home + "jsbin/check-domain.js";
        WnObj oScript = io.fetch(null, scriptPath);
        if (null == oScript || !oScript.isFILE()) {
            return null;
        }
        String cachePath = home + ".domain/check-domain.result.json";
        WnObj oCache = io.fetch(null, cachePath);
        if (!forceCheck && null != oCache) {
            long age = Wn.now() - oCache.lastModified();
            if (age >= 0 && age < CHECK_TTL_MS) {
                String text = io.readText(oCache);
                // 有效期内缓存就是本次结果；空缓存或不是 AjaxReturn 也按 null 返回
                return __parseAjaxReturn(text);
            }
        }

        String cmd = "jsc -f '" + __quote(scriptPath) + "'";
        WNodeExec.Result re = WNodeExec.execAs(services, owner, cmd);
        if (!Ws.isBlank(re.stderr)) {
            return null;
        }
        String text = Ws.trim(re.stdout);
        AjaxReturn result = __parseAjaxReturn(text);
        if (null == result) {
            return null;
        }

        WNodeIo.saveText(io, cachePath, text);
        return result;
    }

    private static AjaxReturn __parseAjaxReturn(String text) {
        if (Ws.isBlank(text)) {
            return null;
        }
        String json = text.trim();
        if (!json.startsWith("{") || !json.endsWith("}")) {
            return null;
        }
        try {
            NutMap bean = Json.fromJson(NutMap.class, json);
            if (null == bean) {
                return null;
            }
            Object okVal = bean.get("ok");
            if (!(okVal instanceof Boolean)) {
                return null;
            }
            AjaxReturn result = new AjaxReturn();
            result.setOk((Boolean) okVal);
            if (bean.has("errCode")) {
                result.setErrCode(bean.getString("errCode"));
            }
            if (bean.has("msg")) {
                result.setMsg(bean.getString("msg"));
            }
            result.setData(bean.get("data"));
            return result;
        }
        catch (RuntimeException e) {
            return null;
        }
    }

    private static String __homePath(WnUser owner) {
        String path = owner.getHomePath();
        if (Ws.isBlank(path)) {
            String grp = owner.getMainGroup();
            path = "/home/" + (Ws.isBlank(grp) ? owner.getName() : grp);
        }
        if (!path.endsWith("/")) {
            path += "/";
        }
        return path;
    }

    private static String __quote(String str) {
        return null == str ? "" : str.replace("'", "'\\''");
    }

}
