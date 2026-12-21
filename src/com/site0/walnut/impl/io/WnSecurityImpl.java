package com.site0.walnut.impl.io;

import org.nutz.lang.util.NutBean;
import org.nutz.lang.util.Proton;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.impl.AbstractWnSecurity;
import com.site0.walnut.login.role.WnRoleRank;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.role.WnRoleList;
import com.site0.walnut.login.role.WnRoleType;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.WnContext;

public class WnSecurityImpl extends AbstractWnSecurity {

    private WnLoginApi auth;

    private WnEvalLink _eval_link;

    public WnSecurityImpl(WnIo io, WnLoginApi auth) {
        super(io);
        this.auth = auth;
        this._eval_link = new WnEvalLink(io);
    }

    @Override
    public WnObj enter(WnObj nd, boolean asNull) {
        return Wn.WC().security(_eval_link, new Proton<WnObj>() {
            protected WnObj exec() {
                WnObj o = __eval_obj(nd);
                return __do_check(o, Wn.Io.RX, asNull);
            }
        });
    }

    @Override
    public WnObj access(WnObj nd, boolean asNull) {
        return Wn.WC().security(_eval_link, new Proton<WnObj>() {
            protected WnObj exec() {
                return __do_check(nd, Wn.Io.R, asNull);
            }
        });
    }

    @Override
    public WnObj read(WnObj nd, boolean asNull) {
        return Wn.WC().security(_eval_link, new Proton<WnObj>() {
            protected WnObj exec() {
                WnObj o = __eval_obj(nd);
                return __do_check(o, Wn.Io.R, asNull);
            }
        });
    }

    @Override
    public WnObj write(WnObj nd, boolean asNull) {
        return Wn.WC().security(_eval_link, new Proton<WnObj>() {
            protected WnObj exec() {
                WnObj o = __eval_obj(nd);
                return __do_check(o, Wn.Io.W, asNull);
            }
        });
    }

    @Override
    public WnObj meta(WnObj nd, boolean asNull) {
        return Wn.WC().security(_eval_link, new Proton<WnObj>() {
            protected WnObj exec() {
                return __do_check(nd, Wn.Io.WX, false);
            }
        });
    }

    @Override
    public WnObj remove(WnObj nd, boolean asNull) {
        return Wn.WC().security(_eval_link, new Proton<WnObj>() {
            protected WnObj exec() {
                // 父目录可写可访问
                if (nd.hasParent())
                    __do_check(nd.parent(), Wn.Io.WX, asNull);

                // 自己可写
                return __do_check(nd, Wn.Io.W, asNull);
            }
        });
    }

    protected WnObj __do_check(WnObj o, int mask, boolean asNull) {
        // 防止空指针
        if (null == o)
            return null;

        // 如果对象过期了，抛错
        if (o.isExpired()) {
            // 确保删除
            io.delete(o);
            if (asNull)
                return null;
            throw Er.create("e.io.obj.expired", o);
        }

        // 当前的线程上下文
        // 我是谁？
        WnContext wc = Wn.WC();
        WnSession se = wc.checkSession();

        // // 对于 root 用户，啥都不检查
        // if ("root".equals(u.name()))
        // return o;
        //

        return __do_check_node(o, mask, asNull, se);
    }

    private WnObj __do_check_node(WnObj o, int mask, boolean asNull, WnSession se) {
        WnRoleList roles = auth.roleLoader(se).getRoles(se.getUser());
        // 对象组给我啥权限
        WnRoleType role = roles.getRoleTypeOfGroup(o.group());

        // 黑名单的话，禁止
        if (WnRoleType.BLOCK == role) {
            if (asNull)
                return null;
            throw Er.create("e.io.forbidden");
        }

        // 对于 root 组成员，啥都不检查
        if (roles.isMemberOfRole("root"))
            return o;

        // 对于对象域的管理员，啥都不检查
        if (roles.isAdminOfRole(o.d1()))
            return o;
        // .........................
        // 获取权限码
        // .........................
        int md;
        
        WnUser u = se.getUser();

        // 系统用户，采用标准权限模型
        if (u.isSysUser()) {
            md = o.mode();
        }
        // 域用户，优先采用自定义权限，因为可能有自定义界面界定了对象对于域用户的各种权限
        else {
            WnRoleRank rank = u.getRank(roles);
            NutBean pvg = o.getCustomizedPrivilege();
            md = rank.evalPvgMode(pvg, o.mode());
        }

        // 本身就是创建者，那么看看 u 部分的权限
        if (o.creator().equals(u.getName())) {
            if (((md >> 6) & mask) == mask)
                return o;
        }

        // .........................
        // 检查权限码
        // .........................
        // o 访客允许进入
        if ((md & mask) == mask)
            return o;

        // g 成员允许进入
        if (WnRoleType.MEMBER == role && ((md >> 3) & mask) == mask)
            return o;

        // u 物主允许进入
        if (WnRoleType.ADMIN == role && ((md >> 6) & mask) == mask)
            return o;

        // 看看是否允许为空
        if (asNull)
            return null;

        // 抛错，没有权限
        throw Er.create("e.io.forbidden", o.path());
    }

    @Override
    public boolean test(WnObj nd, int mode) {
        WnObj nd2 = __eval_obj(nd);

        // 防止空指针
        if (null == nd2 || nd2.isExpired())
            return false;

        // 执行检查
        WnContext wc = Wn.WC();
        WnObj obj = wc.security(null, new Proton<WnObj>() {
            protected WnObj exec() {
                return __do_check(nd2, mode, true);
            }
        });

        // 得到结果
        return null != obj;
    }

    @Override
    public boolean test(WnObj nd, int mode, WnSession se) {
        WnObj nd2 = __eval_obj(nd);

        // 防止空指针
        if (null == nd2 || nd2.isExpired())
            return false;

        // 执行检查
        WnContext wc = Wn.WC();
        WnObj obj = wc.security(null, new Proton<WnObj>() {
            protected WnObj exec() {
                return __do_check_node(nd2, mode, true, se);
            }
        });

        // 得到结果
        return null != obj;
    }

}
