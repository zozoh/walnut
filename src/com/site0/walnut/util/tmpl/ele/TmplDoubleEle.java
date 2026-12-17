package com.site0.walnut.util.tmpl.ele;

import java.text.DecimalFormat;

import com.site0.walnut.util.Ws;

public class TmplDoubleEle extends TmplDynamicEle {

    private DecimalFormat decFormat;

    public TmplDoubleEle(String key, String fmt, String dft) {
        super("double", key, fmt, dft);
        // this.fmt = Ws.sNull(fmt, "%#.2f");
        this.fmt = Ws.sNull(fmt, "0.######");
        if (this.fmt.indexOf('%') >= 0) {
            // 采用普通的格式化，那么就不需要 decFormat
        } else {
            this.decFormat = new DecimalFormat(this.fmt);
        }
    }

    @Override
    protected String _val(Object val) {
        Double n = __cast_num(val, Double.class, "double");
        if (null != n) {
            if (null != this.decFormat) {
                return this.decFormat.format(n);
            }
            return String.format(fmt, n);
        }
        return null;
    }

}
