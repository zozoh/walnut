package com.site0.walnut.ext.sys.wnode.hdl;

import com.site0.walnut.ext.sys.wnode.bean.WNodePingInfo;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.JvmHdlParamArgs;
import com.site0.walnut.impl.box.WnSystem;

/**
 * {@code wnode @ping}：模拟 {@code /wnode/v1/ping}，输出契约里的 data。
 */
@JvmHdlParamArgs("cqn")
public class wnode_ping extends WNodeHdl {

    @Override
    public void invoke(WnSystem sys, JvmHdlContext hc) throws Exception {
        WNodePingInfo data = this.service(hc).ping();
        this.output(sys, hc, data);
    }

}
