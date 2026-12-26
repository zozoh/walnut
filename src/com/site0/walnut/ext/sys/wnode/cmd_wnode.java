package com.site0.walnut.ext.sys.wnode;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.sys.wnode.hdl.WNodeHdl;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.JvmHdlExecutor;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.login.role.WnRoleList;
import com.site0.walnut.login.usr.WnUser;

import java.util.List;

/**
 * {@code wnode} 命令：在 wn-term 控制台直接操作 1.2 agent-walnut 契约的四个能力。
 *
 * <p>
 * 与 HTTP 控制器共用 {@link WNodeService}，但不走令牌和来源检查，改走控制台角色检查：
 * </p>
 * <ul>
 * <li>{@code root} 或 {@code wnode} 组的成员及以上（MEMBER / ADMIN）——可操作任意域；</li>
 * <li>否则，{@code @info/@schema/@init} 指定的每个域，都必须是该域对应组的 ADMIN。</li>
 * <li>{@code @ping} 只要求有登录身份。</li>
 * </ul>
 *
 * <p>
 * 域名写在主命令参数里，1-n 个：<code>wnode demo @schema</code>、
 * <code>wnode demo1 demo2 @schema</code>。{@code @ping} 不需要域名。
 * </p>
 */
public class cmd_wnode extends JvmHdlExecutor {

    @Override
    protected void _find_hdl_name(WnSystem sys, JvmHdlContext hc) {
        // 契约语法：wnode demo1 demo2 @schema
        // 域名等主命令参数在 @子命令 前面；把 @子命令 挪到参数表最前面，
        // 让 JvmHdlExecutor 照常把它当处理器名，其他参数原样交给处理器解析。
        int hdlIndex = -1;
        for (int i = 0; i < hc.args.length; i++) {
            if (hc.args[i].startsWith("@")) {
                hdlIndex = i;
                break;
            }
        }
        if (hdlIndex >= 0) {
            String[] newArgs = new String[hc.args.length];
            newArgs[0] = hc.args[hdlIndex].substring(1);
            int pos = 1;
            for (int i = 0; i < hc.args.length; i++) {
                if (i != hdlIndex) {
                    newArgs[pos++] = hc.args[i];
                }
            }
            hc.args = newArgs;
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
        boolean globalAdmin = roles.isMemberOfRole("root") || roles.isMemberOfRole("wnode");

        // @ping 不查域；其余子命令必须对每个指定域有该域组的 ADMIN
        if (!globalAdmin && !"ping".equals(hc.hdlName)) {
            String errCode = "e.wnode." + hc.hdlName + ".bad_req";
            List<String> domains = WNodeNames.checkDomains(hc.params.vals, errCode);
            for (String domain : domains) {
                if (!roles.isAdminOfRole(domain)) {
                    throw Er.create("e.cmd.wnode.not_domain_admin", domain);
                }
            }
        }

        hc.setv(WNodeHdl.ATTR_SERVICE, new WNodeService(sys.services));
    }

}
