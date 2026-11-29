package com.site0.walnut.ext.data.tmpl.hdl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.data.tmpl.TmplContext;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.util.ZParams;

/**
 * #497 P2: an empty template must fail loudly.
 */
public class TmplLoadEmptyTest {

    @Test
    public void empty_template_must_fail_loudly() {
        WnSystem sys = new WnSystem(new WnServiceHolder());
        TmplContext fc = new TmplContext();
        ZParams params = ZParams.parse(new String[]{" "}, null);

        tmpl_load load = new tmpl_load();
        try {
            load.process(sys, fc, params);
            fail("empty template must fail with e.cmd.tmpl.empty, but returned silently");
        }
        catch (Exception e) {
            assertEquals("e.cmd.tmpl.empty", Er.wrap(e).getKey());
        }
    }
}
