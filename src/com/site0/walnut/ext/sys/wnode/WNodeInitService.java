package com.site0.walnut.ext.sys.wnode;

import java.util.List;

import org.nutz.web.WebException;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInitInfo;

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

    public static final String LOCK_PREFIX = "wnode:init:";

    protected final WnServiceHolder services;

    public WNodeInitService(WnServiceHolder services) {
        this.services = services;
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
        throw __notYet("init");
    }

    protected WebException __notYet(String method) {
        return Er.create("e.wnode.not_implemented", "WNodeInitService." + method);
    }

}
