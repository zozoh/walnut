package com.site0.walnut.ext.sys.wnode;

import com.site0.walnut.WNodeService;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.sys.wnode.hdl.WNodeHdl;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.JvmHdlExecutor;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.login.role.WnRoleList;
import com.site0.walnut.login.usr.WnUser;

/**
 * {@code wnode} 命令：在 wn-term 控制台直接操作 1.2 agent-walnut 契约的四个能力。
 *
 * <p>
 * 与 HTTP 控制器共用 {@link WNodeService}，但不走令牌和来源检查，改走控制台角色检查：
 * </p>
 * <ul>
 * <li>{@code root} 或 {@code wnode} 组的成员及以上（MEMBER / ADMIN）——可操作任意域；</li>
 * <li>否则必须是自己所在域（主组）的 ADMIN，且只能操作自己的域。</li>
 * </ul>
 *
 * <p>
 * 子命令支持 {@code wnode @ping}（契约里的写法）和 {@code wnode ping} 两种写法。
 * </p>
 */
public class cmd_wnode extends JvmHdlExecutor {

    @Override
    protected void _find_hdl_name(WnSystem sys, JvmHdlContext hc) {
        // 契约里的子命令写作 @ping / @info / @schema / @init；
        // 兼容不带 @ 的写法（与 app init 之类的子命令一致）
        if (hc.args.length > 0 && hc.args[0].startsWith("@")) {
            hc.args = hc.args.clone();
            hc.args[0] = hc.args[0].substring(1);
        }
        super._find_hdl_name(sys, hc);
    }

    @Override
    protected void _before_invoke(WnSystem sys, JvmHdlContext hc) throws Exception {
        WnUser me = sys.getMe();
        if (null == me) {
            throw Er.create("e.cmd.wnode.no_pvg");
        }

        WnRoleList roles = sys.roles().getRoles(me);
        String myDomain = me.getMainGroup();
        boolean globalAdmin = roles.isMemberOfRole("root") || roles.isMemberOfRole("wnode");

        if (!globalAdmin) {
            // 不是全局管理员，就必须是自己所在域的 ADMIN
            if (!roles.isAdminOfRole(myDomain)) {
                throw Er.create("e.cmd.wnode.no_pvg", me.getName());
            }
        }

        hc.setv(WNodeHdl.ATTR_SERVICE, new WNodeService(sys.services));
        hc.setv(WNodeHdl.ATTR_GLOBAL_ADMIN, globalAdmin);
        hc.setv(WNodeHdl.ATTR_MY_DOMAIN, myDomain);
    }

}
