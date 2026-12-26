package com.site0.walnut.ext.sys.wnode.hdl;

import org.nutz.json.Json;

import com.site0.walnut.WNodeService;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.impl.box.JvmHdl;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.WnSystem;

/**
 * {@code wnode} 子命令的公共基类：取服务、控制台角色收窄、输出 JSON。
 */
public abstract class WNodeHdl implements JvmHdl {

    public static final String ATTR_SERVICE = "wnode-service";

    public static final String ATTR_GLOBAL_ADMIN = "wnode-global-admin";

    public static final String ATTR_MY_DOMAIN = "wnode-my-domain";

    protected WNodeService service(JvmHdlContext hc) {
        return hc.getAs(ATTR_SERVICE, WNodeService.class);
    }

    protected boolean isGlobalAdmin(JvmHdlContext hc) {
        return hc.getBoolean(ATTR_GLOBAL_ADMIN, false);
    }

    protected String myDomain(JvmHdlContext hc) {
        return hc.getString(ATTR_MY_DOMAIN);
    }

    protected void checkDomainAccess(JvmHdlContext hc, String domain) {
        if (this.isGlobalAdmin(hc)) {
            return;
        }
        String mine = this.myDomain(hc);
        if (null == mine || !mine.equals(domain)) {
            throw Er.create("e.cmd.wnode.not_my_domain", domain);
        }
    }

    protected void output(WnSystem sys, JvmHdlContext hc, Object data) {
        sys.out.println(Json.toJson(data, hc.jfmt));
    }

}
