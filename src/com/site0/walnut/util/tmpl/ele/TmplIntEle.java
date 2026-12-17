package com.site0.walnut.util.tmpl.ele;

import com.site0.walnut.util.Ws;

public class TmplIntEle extends TmplDynamicEle {

    public TmplIntEle(String key, String fmt, String dft) {
        super("int", key, fmt, dft);
        this.fmt = Ws.sNull(fmt, "%d");
    }

    @Override
    protected String _val(Object val) {
        Integer n = __cast_num(val, Integer.class, "int");
        if (null != n) {
            return String.format(fmt, n);
        }
        return null;
    }

}
