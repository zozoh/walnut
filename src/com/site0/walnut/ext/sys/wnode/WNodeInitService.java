package com.site0.walnut.ext.sys.wnode;

import java.util.ArrayList;
import java.util.List;

import org.nutz.web.WebException;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.lock.WnLock;
import com.site0.walnut.api.lock.WnLockApi;
import com.site0.walnut.api.lock.WnLockFailException;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInitInfo;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.Ws;

/**
 * {@code /wnode/v1/init} 的算法：用域主用户身份执行 {@code app init}。
 *
 * <p>
 * 按现有 {@code app init} 的模板查找顺序找到模板并应用，完成后读取
 * {@code ~/.domain/domain.version.json} 返回 {@code {name, version, layout-fingerprint, init-at}}。
 * </p>
 */
public class WNodeInitService {

    public static final String LOCK_PREFIX = "wnode:init:";

    private static final long LOCK_DURATION_MS = 10L * 60L * 1000L;

    protected final WnServiceHolder services;

    protected final WNodeDomainInfoService domains;

    public WNodeInitService(WnServiceHolder services) {
        this(services, new WNodeDomainInfoService(services, new WNodeSchemaService(services)));
    }

    public WNodeInitService(WnServiceHolder services, WNodeDomainInfoService domains) {
        this.services = services;
        this.domains = domains;
    }

    /**
     * 一个域的初始化锁名。锁是域级锁：同一域同时只允许一个 {@code app init}。
     */
    public static String lockName(String domain) {
        return LOCK_PREFIX + domain;
    }

    /**
     * 按顺序执行多个域的 {@code app init}。
     *
     * <p>
     * 任一域失败即抛错（msg 要带失败域名）；前面已成功域不回滚，也不重放整批。
     * 每个域开始时先取域级锁，完成后释放。{@code app init} 完成后显式 touch
     * {@code ~/.domain/domain.version.json}，确保对象 {@code lm} 刷新（作为 {@code init-at}）。
     * 取不到域级锁（同一域正有另一个 init 在执行）时抛 {@code e.wnode.init.locked}。
     * </p>
     *
     * @param domains
     *            域名列表（调用方已校验、按请求顺序）
     * @return 与传入顺序一致的初始化结果 POJO 列表
     * @throws org.nutz.web.WebException
     *             缺域名/域名不合法时 {@code e.wnode.init.bad_req}；锁被占用时
     *             {@code e.wnode.init.locked}
     */
    public List<WNodeInitInfo> init(List<String> domains) {
        WnIo io = services.getIo();
        List<WNodeInitInfo> results = new ArrayList<>();
        for (String domain : domains) {
            WNodeInitInfo info = WNodeIo.noSecurity(io, () -> __initOne(io, domain));
            results.add(info);
        }
        return results;
    }

    private WNodeInitInfo __initOne(WnIo io, String domain) {
        WnUser owner;
        try {
            owner = domains.checkOwner(domain);
        }
        catch (WebException e) {
            if (e.isKey("e.wnode.info.domain_not_found")) {
                throw Er.create("e.wnode.init.domain_not_found", domain);
            }
            throw e;
        }
        WnLockApi lockApi = services.getLockApi();
        WnLock lock;
        try {
            String lockOwner = __currentUserName();
            lock = lockApi.tryLock(lockName(domain),
                                   lockOwner,
                                   "wnode init: " + domain,
                                   LOCK_DURATION_MS);
        }
        catch (WnLockFailException e) {
            throw Er.create("e.wnode.init.locked", domain);
        }

        try {
            WNodeExec.Result re = WNodeExec.execAs(services, owner, "app init");
            if (!Ws.isBlank(re.stderr)) {
                throw Er.create("e.wnode.init.failed",
                                domain + ": " + Ws.trim(re.stderr));
            }

            String home = __homePath(owner);
            String versionPath = home + ".domain/domain.version.json";
            WnObj oVer = io.fetch(null, versionPath);
            if (null == oVer) {
                throw Er.create("e.wnode.init.failed",
                                domain + ": domain.version.json not found after app init");
            }
            WNodeIo.touch(io, oVer);

            WNodeInitInfo info = domains.versionOf(domain);
            if (Ws.isBlank(info.getVersion())) {
                throw Er.create("e.wnode.init.failed",
                                domain + ": empty version in domain.version.json");
            }
            return info;
        }
        catch (RuntimeException e) {
            if (e instanceof WebException
                && (((WebException) e).isKey("e.wnode.init.failed")
                    || ((WebException) e).isKey("e.wnode.init.locked"))) {
                throw e;
            }
            throw Er.create(e, "e.wnode.init.failed", domain + ": " + e.getMessage());
        }
        finally {
            try {
                lockApi.freeLock(lock);
            }
            catch (Exception ignored) {
                // 释放失败不覆盖主流程结果
            }
        }
    }

    private static String __currentUserName() {
        WnUser me = Wn.WC().getMe();
        return null == me ? "wnode" : me.getName();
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

}
