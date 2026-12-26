package com.site0.walnut.ext.sys.wnode.hdl;

import java.util.Collections;

import org.nutz.lang.util.NutMap;

import com.site0.walnut.WNodeService;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.JvmHdlParamArgs;
import com.site0.walnut.impl.box.WnSystem;

/**
 * {@code wnode @schema}：模拟 {@code /wnode/v1/schema}。
 *
 * <p>
 * root / wnode 组可以做全域重算；域管理员只重算自己所在的域（缩小后的 domains 列表）。
 * </p>
 */
@JvmHdlParamArgs("cqn")
public class wnode_schema extends WNodeHdl {

    @Override
    public void invoke(WnSystem sys, JvmHdlContext hc) throws Exception {
        WNodeService service = this.service(hc);
        NutMap data;
        if (this.isGlobalAdmin(hc)) {
            data = service.schema();
        } else {
            data = service.schema(Collections.singletonList(this.myDomain(hc)));
        }
        this.output(sys, hc, data);
    }

}
