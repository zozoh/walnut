package com.site0.walnut.ext.sys.wnode.hdl;

import java.util.ArrayList;
import java.util.List;

import com.site0.walnut.ext.sys.wnode.WNodeNames;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInfo;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.JvmHdlParamArgs;
import com.site0.walnut.impl.box.WnSystem;

/**
 * {@code wnode <domain>... @info [--reload-schema] [--force-check]}：
 * 模拟 {@code /wnode/v1/info}，输出契约里的 data。
 */
@JvmHdlParamArgs(value = "cqn", regex = "^(reload-schema|force-check)$")
public class wnode_info extends WNodeHdl {

    @Override
    public void invoke(WnSystem sys, JvmHdlContext hc) throws Exception {
        List<String> domains = WNodeNames.checkDomains(hc.params.vals, "e.wnode.info.bad_req");

        boolean reloadSchema = hc.params.is("reload-schema");
        boolean forceCheck = hc.params.is("force-check");
        List<WNodeInfo> list = new ArrayList<>();
        for (String domain : domains) {
            list.add(this.service(hc).info(domain, reloadSchema, forceCheck));
        }
        Object data = list.size() == 1 ? list.get(0) : list;
        this.output(sys, hc, data);
    }

}
