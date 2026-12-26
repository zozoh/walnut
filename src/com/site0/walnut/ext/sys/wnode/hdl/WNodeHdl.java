package com.site0.walnut.ext.sys.wnode.hdl;

import org.nutz.json.Json;

import com.site0.walnut.ext.sys.wnode.WNodeService;
import com.site0.walnut.impl.box.JvmHdl;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.WnSystem;

/**
 * {@code wnode} 子命令的公共基类：取服务、控制台角色收窄、输出 JSON。
 */
public abstract class WNodeHdl implements JvmHdl {

    public static final String ATTR_SERVICE = "wnode-service";

    protected WNodeService service(JvmHdlContext hc) {
        return hc.getAs(ATTR_SERVICE, WNodeService.class);
    }

    protected void output(WnSystem sys, JvmHdlContext hc, Object data) {
        sys.out.println(Json.toJson(data, hc.jfmt));
    }

}
