package com.site0.walnut.ext.data.sqlx.loader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Test;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;

/**
 * #497 P2: an empty SQL file must fail loudly.
 */
public class WnSqlHolderEmptyTest {

    @Test
    public void empty_sql_file_must_fail_loudly() {
        WnIo io = mock(WnIo.class);
        WnObj oDir = mock(WnObj.class);
        WnObj oSql = mock(WnObj.class);
        when(io.check(oDir, "foo/bar.sql")).thenReturn(oSql);
        when(io.readText(oSql)).thenReturn("");

        WnSqlHolder holder = new WnSqlHolder(io, oDir);
        try {
            holder.get("foo.bar");
            fail("empty sql file must fail with e.cmd.sqlx.empty, but returned silently");
        }
        catch (Exception e) {
            assertEquals("e.cmd.sqlx.empty", Er.wrap(e).getKey());
        }
    }
}
