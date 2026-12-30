package com.site0.walnut.web2.controller.wnode;

import java.util.List;

import org.nutz.lang.util.NutMap;

import com.site0.walnut.ext.sys.wnode.WNodeNames;
import com.site0.walnut.ext.sys.wnode.WNodeService;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInitInfo;
import com.site0.walnut.mvc.WnMvcContext;
import com.site0.walnut.mvc.WnMvcView;

/**
 * {@code /wnode/v1/init}：按域名（多个用半角逗号分隔）执行 {@code app init}。
 */
public class WNodeV1InitController extends AbstractWNodeV1Controller {

    @Override
    protected WnMvcView handleV1(WnMvcContext ctx) {
        NutMap params = params(ctx.request());
        String raw = paramString(params, "domain", "e.wnode.init.bad_req");
        List<String> domains = WNodeNames.checkDomains(raw == null ? new String[0]
                                                                   : new String[]{raw},
                                                       "e.wnode.init.bad_req");

        WNodeService service = new WNodeService(services(ctx));
        List<WNodeInitInfo> list = service.init(domains);
        return WnMvcView.ajax(list.size() == 1 ? list.get(0) : list);
    }

}
