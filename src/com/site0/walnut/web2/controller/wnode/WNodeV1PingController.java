package com.site0.walnut.web2.controller.wnode;

import com.site0.walnut.ext.sys.wnode.WNodeService;
import com.site0.walnut.mvc.WnMvcContext;
import com.site0.walnut.mvc.WnMvcView;

/**
 * {@code /wnode/v1/ping}：探活。
 */
public class WNodeV1PingController extends AbstractWNodeV1Controller {

    @Override
    protected WnMvcView handleV1(WnMvcContext ctx) {
        WNodeService service = new WNodeService(services(ctx));
        return WnMvcView.ajax(service.ping());
    }

}
