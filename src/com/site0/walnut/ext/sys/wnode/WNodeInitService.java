package com.site0.walnut.ext.sys.wnode;

import java.util.List;

import org.nutz.lang.util.NutMap;
import org.nutz.web.WebException;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;

/**
 * {@code /wnode/v1/init} 的算法：用域主用户身份执行 {@code app init}。
 *
 * <p>
 * 按现有 {@code app init} 的模板查找顺序找到模板并应用，完成后读取
 * {@code ~/.domain/domain.version.json} 返回 {@code {name, version, layout-fingerprint, init-at}}。
 * </p>
 *
 * <p>
 * TODO 目前是接口骨架，业务逻辑尚未实现（方法会抛 {@code e.wnode.not_implemented}）。
 * </p>
 */
public class WNodeInitService {

    protected final WnServiceHolder services;

    public WNodeInitService(WnServiceHolder services) {
        this.services = services;
    }

    /**
     * 按顺序执行多个域的 {@code app init}。
     *
     * <p>
     * 任一域失败即抛错（msg 要带失败域名）；前面已成功域不回滚，也不重放整批。
     * 同一域并发初始化的锁/约束尚未实现，契约里只写了「同一域不要并发初始化」。
     * </p>
     *
     * @param domains
     *            域名列表（调用方已校验、按请求顺序）
     * @return 与传入顺序一致的初始化结果，每项
     *         {@code {name, version, layout-fingerprint, init-at}}
     */
    public List<NutMap> init(List<String> domains) {
        throw __notYet("init");
    }

    protected WebException __notYet(String method) {
        return Er.create("e.wnode.not_implemented", "WNodeInitService." + method);
    }

}
