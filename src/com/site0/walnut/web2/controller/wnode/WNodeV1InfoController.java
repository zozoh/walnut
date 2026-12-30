package com.site0.walnut.web2.controller.wnode;

import org.nutz.lang.util.NutMap;

import com.site0.walnut.ext.sys.wnode.WNodeService;
import com.site0.walnut.mvc.WnMvcContext;
import com.site0.walnut.mvc.WnMvcView;

/**
 * {@code /wnode/v1/info}：查域信息。
 */
public class WNodeV1InfoController extends AbstractWNodeV1Controller {

    @Override
    protected WnMvcView handleV1(WnMvcContext ctx) {
        NutMap params = params(ctx.request());
        String domain = singleDomain(params, "e.wnode.info.bad_req");
        boolean reloadSchema = paramBool(params, "reload-schema", "e.wnode.info.bad_req");
        boolean forceCheck = paramBool(params, "force-check", "e.wnode.info.bad_req");

        WNodeService service = new WNodeService(services(ctx));
        return WnMvcView.ajax(service.info(domain, reloadSchema, forceCheck));
    }

}
