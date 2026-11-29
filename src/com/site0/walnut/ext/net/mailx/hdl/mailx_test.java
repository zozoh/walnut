package com.site0.walnut.ext.net.mailx.hdl;

import java.util.List;

import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.ext.net.mailx.MailxContext;
import com.site0.walnut.ext.net.mailx.MailxFilter;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.ZParams;

public class mailx_test extends MailxFilter {

    @Override
    protected void process(WnSystem sys, MailxContext fc, ZParams params) {
        // 禁止发送
        fc.setQuiet(true);

        // 读取邮件列表
        String srcDir = fc.config.fs.getHome();
        WnObj oSrcDir = Wn.getObj(sys, srcDir);

        // 得到收件箱文件夹名称
        String inbox = fc.config.fs.getInboxpPrefix(params.val(0));
        WnObj oInboxDir = sys.io.check(oSrcDir, inbox);

        // 列出全部未处理邮件
        // List<WnObj> list = sys.io.getChildren(oSrcDir, inbox);
        List<WnObj> list = sys.io.getChildren(oInboxDir, null);
        int N = list.size();
        sys.out.printlnf("found N=%s", N);
    }

}
