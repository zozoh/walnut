package com.site0.walnut.ext.sys.wnode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.BaseBoxTest;
import com.site0.walnut.login.role.WnRoleType;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.login.usr.WnSimpleUser;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wlang;
import com.site0.walnut.util.Wn;

/**
 * {@code wnode} 命令的用法与权限规则。
 *
 * <p>语法：域名写在主命令参数里，1-n 个，放在 {@code @子命令} 前面。</p>
 */
public class cmd_wnodeTest extends BaseBoxTest {

    private WnSession rootSe;

    @Override
    protected void on_before() {
        super.on_before();
        rootSe = auth.createSession(root, Wn.SET_UNIT_TEST);
        this.useSe(rootSe);
    }

    @Override
    protected void on_after() {
        try {
            if (null != rootSe) {
                auth.removeSession(rootSe);
            }
        }
        finally {
            super.on_after();
        }
    }

    private void useSe(WnSession se) {
        Wn.WC().setSession(se);
        bc.session = se;
        box.setup(bc);
        cleanOutputAndErr();
    }

    private WnUser addUser(String name) {
        WnSimpleUser u = new WnSimpleUser(name);
        u.genSaltAndRawPasswd("123456");
        return auth.addUser(u);
    }

    private WnUser useUser(String name) {
        WnUser u = auth.checkUser(name);
        WnSession se = auth.createSession(u, Wn.SET_UNIT_TEST);
        this.useSe(se);
        return u;
    }

    @Test
    public void test_schema_domains_in_main_args() {
        addUser("demo1");
        addUser("demo2");

        box.run("wnode demo1 demo2 @schema -cqn");
        assertEquals(terrs(), "");

        NutMap re = Wlang.map(outs());
        assertEquals("WN-NODE-SCHEMA/1", re.getString("protocol"));
        List<?> domains = (List<?>) re.get("domains");
        assertEquals(2, domains.size());
        assertEquals("demo1", ((Map<?, ?>) domains.get(0)).get("name"));
        assertEquals("demo2", ((Map<?, ?>) domains.get(1)).get("name"));
        assertTrue(((List<?>) ((Map<?, ?>) domains.get(0)).get("daos")).isEmpty());
    }

    @Test
    public void test_domain_admin_required_for_each_domain() {
        addUser("demo");
        addUser("outsider");
        useUser("outsider");

        // 不是 demo 组 ADMIN：拒绝
        box.run("wnode demo @schema -cqn");
        assertEquals("", outs());
        assertTrue(terrs(), terrs().contains("e.cmd.wnode.not_domain_admin"));

        // @ping 只要求登录：允许
        cleanOutputAndErr();
        box.run("wnode @ping -cqn");
        assertEquals(terrs(), "");
        assertTrue(outs(), outs().contains("\"walnut\""));

        // 成为 demo 组 ADMIN 后允许
        WnUser outsider = auth.checkUser("outsider");
        auth.addRole(outsider, "demo", WnRoleType.ADMIN);
        this.useUser("outsider");
        box.run("wnode demo @schema -cqn");
        assertEquals(terrs(), "");
        assertTrue(outs(), outs().contains("WN-NODE-SCHEMA/1"));
    }

    @Test
    public void test_wnode_member_can_access_any_domain() {
        addUser("demo");
        WnUser worker = addUser("worker");
        auth.addRole(worker, "wnode", WnRoleType.MEMBER);
        this.useUser("worker");

        box.run("wnode demo @schema -cqn");
        assertEquals(terrs(), "");
        assertTrue(outs(), outs().contains("WN-NODE-SCHEMA/1"));
    }

}
