package com.site0.walnut.ext.sys.wnode.hdl;

import java.util.ArrayList;
import java.util.List;

import com.site0.walnut.ext.sys.wnode.WNodeNames;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInitInfo;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.JvmHdlParamArgs;
import com.site0.walnut.impl.box.WnSystem;

/**
 * {@code wnode demo1 demo2 @init}：模拟 {@code /wnode/v1/init}。
 *
 * <p>
 * 域名写在主命令参数里，1-n 个；按展开后的顺序逐个初始化。
 * </p>
 */
@JvmHdlParamArgs("cqn")
public class wnode_init extends WNodeHdl {

    @Override
    public void invoke(WnSystem sys, JvmHdlContext hc) throws Exception {
        List<String> domains = WNodeNames.checkDomains(hc.params.vals, "e.wnode.init.bad_req");
        List<WNodeInitInfo> list = this.service(hc).init(domains);
        Object data = list.size() == 1 ? list.get(0) : list;
        this.output(sys, hc, data);
    }

}
