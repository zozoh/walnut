package com.site0.walnut.ext.data.utf8_bom;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.impl.box.JvmExecutor;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.ZParams;

/**
 * 检查并补齐文件的 UTF-8 BOM 头。
 *
 * <p>
 * 用法：<code>utf8_bom -add &lt;文件路径&gt; [-quiet]</code>
 */
public class cmd_utf8_bom extends JvmExecutor {

    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    @Override
    public void exec(WnSystem sys, String[] args) throws Exception {
        ZParams params = ZParams.parse(args, "^(add|quiet)$");
        if (!params.is("add")) {
            throw Er.create("e.cmd.utf8_bom.need_add");
        }

        String ph = params.val_check(0);
        WnObj o = Wn.checkObj(sys, ph);
        if (o.isDIR()) {
            throw Er.create("e.cmd.utf8_bom.is_dir", ph);
        }

        byte[] data = sys.io.readBytes(o);
        if (null == data) {
            data = new byte[0];
        }
        if (__hasBom(data)) {
            if (!params.is("quiet")) {
                sys.out.println("已存在 BOM，跳过");
            }
            return;
        }

        byte[] out = new byte[data.length + BOM.length];
        System.arraycopy(BOM, 0, out, 0, BOM.length);
        System.arraycopy(data, 0, out, BOM.length, data.length);
        sys.io.writeBytes(o, out);

        if (!params.is("quiet")) {
            sys.out.println("已经添加完成 BOM");
        }
    }

    private boolean __hasBom(byte[] data) {
        return data.length >= BOM.length
               && data[0] == BOM[0]
               && data[1] == BOM[1]
               && data[2] == BOM[2];
    }
}
