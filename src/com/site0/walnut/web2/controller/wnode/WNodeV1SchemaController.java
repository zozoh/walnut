package com.site0.walnut.web2.controller.wnode;

import org.nutz.lang.util.NutMap;

import com.site0.walnut.ext.sys.wnode.WNodeService;
import com.site0.walnut.mvc.WnMvcContext;
import com.site0.walnut.mvc.WnMvcView;

/**
 * {@code /wnode/v1/schema}：查看或重算域 schema。
 */
public class WNodeV1SchemaController extends AbstractWNodeV1Controller {

    @Override
    protected WnMvcView handleV1(WnMvcContext ctx) {
        NutMap params = params(ctx.request());
        String domain = singleDomain(params, "e.wnode.schema.bad_req");
        boolean reloadSchema = paramBool(params, "reload-schema", "e.wnode.schema.bad_req");

        WNodeService service = new WNodeService(services(ctx));
        return WnMvcView.ajax(service.schema(domain, reloadSchema));
    }

}
