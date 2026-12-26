package com.site0.walnut.ext.sys.wnode.hdl;

import java.util.ArrayList;
import java.util.List;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.sys.wnode.WNodeNames;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.JvmHdlParamArgs;
import com.site0.walnut.impl.box.WnSystem;

/**
 * {@code wnode @init <domain>[,<domain>...] ...}：模拟 {@code /wnode/v1/init}。
 *
 * <p>
 * 每个参数可以是一个域名，也可以是半角逗号分隔的多个域名；按展开后的顺序逐个初始化。
 * </p>
 */
@JvmHdlParamArgs("cqn")
public class wnode_init extends WNodeHdl {

    @Override
    public void invoke(WnSystem sys, JvmHdlContext hc) throws Exception {
        List<String> domains = new ArrayList<>();
        for (String val : hc.params.vals) {
            String[] parts = val.split(",", -1);
            for (String part : parts) {
                domains.add(WNodeNames.checkDomain(part, "e.wnode.init.bad_req"));
            }
        }
        if (domains.isEmpty()) {
            throw Er.create("e.wnode.init.bad_req");
        }

        for (String domain : domains) {
            this.checkDomainAccess(hc, domain);
        }

        Object data = this.service(hc).init(domains);
        this.output(sys, hc, data);
    }

}
