package com.site0.walnut.ext.sys.wnode.hdl;

import java.util.List;

import com.site0.walnut.ext.sys.wnode.WNodeNames;
import com.site0.walnut.ext.sys.wnode.WNodeService;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaInfo;
import com.site0.walnut.impl.box.JvmHdlContext;
import com.site0.walnut.impl.box.JvmHdlParamArgs;
import com.site0.walnut.impl.box.WnSystem;

/**
 * {@code wnode demo @schema}：模拟 {@code /wnode/v1/schema}。
 */
@JvmHdlParamArgs(value = "cqn", regex = "^(reload-schema)$")
public class wnode_schema extends WNodeHdl {

    @Override
    public void invoke(WnSystem sys, JvmHdlContext hc) throws Exception {
        List<String> domains = WNodeNames.checkDomains(hc.params.vals,
                                                       "e.wnode.schema.bad_req");
        boolean reloadSchema = hc.params.is("reload-schema");

        WNodeService service = this.service(hc);
        WNodeSchemaInfo data = service.schema(domains, reloadSchema);
        this.output(sys, hc, data);
    }

}
