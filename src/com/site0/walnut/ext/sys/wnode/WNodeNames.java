package com.site0.walnut.ext.sys.wnode;

import java.util.ArrayList;
import java.util.List;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.util.Ws;

/**
 * wnode 契约的输入名字检查：域名、DAO 名、请求里的名字参数。
 *
 * <p>
 * 目前只排除空串与路径分隔符（1.4 说「域名和 DAO 名来自本机对象名，不能含路径分隔符」）。
 * 是否还要限制成 Walnut 用户名规则 {@code ^[0-9a-zA-Z_]{2,}$}，留待确认。
 * </p>
 */
public final class WNodeNames {

    public static String checkDomain(String domain, String errCode) {
        if (Ws.isBlank(domain)) {
            throw Er.create(errCode, domain);
        }
        String nm = domain.trim();
        if (".".equals(nm) || "..".equals(nm) || nm.indexOf('/') >= 0 || nm.indexOf('\\') >= 0) {
            throw Er.create(errCode, domain);
        }
        return nm;
    }

    public static String checkDao(String dao, String errCode) {
        if (Ws.isBlank(dao)) {
            throw Er.create(errCode, dao);
        }
        String nm = dao.trim();
        if (".".equals(nm) || "..".equals(nm) || nm.indexOf('/') >= 0 || nm.indexOf('\\') >= 0) {
            throw Er.create(errCode, dao);
        }
        return nm;
    }

    /**
     * 把命令/参数里的域名表（每个元素可以是半角逗号分隔的多个域名）展开并逐个检查。
     */
    public static List<String> checkDomains(String[] vals, String errCode) {
        List<String> domains = new ArrayList<>();
        if (null != vals) {
            for (String val : vals) {
                if (null == val) {
                    continue;
                }
                String[] parts = val.split(",", -1);
                for (String part : parts) {
                    domains.add(checkDomain(part, errCode));
                }
            }
        }
        if (domains.isEmpty()) {
            throw Er.create(errCode);
        }
        return domains;
    }

    private WNodeNames() {}

}
