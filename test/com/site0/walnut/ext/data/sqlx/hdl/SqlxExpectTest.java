package com.site0.walnut.ext.data.sqlx.hdl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Map;

import org.junit.Test;
import org.nutz.lang.util.NutMap;
import org.nutz.web.WebException;

import com.site0.walnut.ext.data.sqlx.SqlxContext;
import com.site0.walnut.ext.data.sqlx.cmd_sqlx;
import com.site0.walnut.ext.data.sqlx.processor.SqlExecResult;
import com.site0.walnut.impl.box.JvmFilterExecutor;
import com.site0.walnut.util.ZParams;

public class SqlxExpectTest {

    private static ZParams P(String... args) {
        return ZParams.parse(args, null);
    }

    private static SqlxContext execResult(int updateCount, int batchTotal) {
        SqlExecResult re = new SqlExecResult();
        re.updateCount = updateCount;
        re.batchTotal = batchTotal;
        SqlxContext fc = new SqlxContext();
        fc.result = re;
        return fc;
    }

    private static SqlxContext rows(int n) {
        NutMap[] arr = new NutMap[n];
        for (int i = 0; i < n; i++) {
            arr[i] = new NutMap();
        }
        SqlxContext fc = new SqlxContext();
        fc.result = Arrays.asList(arr);
        return fc;
    }

    private static void expectFail(SqlxContext fc, String key, ZParams params) {
        sqlx_expect h = new sqlx_expect();
        try {
            h.process(null, fc, params);
            fail("should fail with " + key);
        }
        catch (WebException e) {
            assertEquals(key, e.getKey());
        }
    }

    @Test
    public void testUpdateCountPass() {
        new sqlx_expect().process(null, execResult(2, 1), P("updateCount", "2"));
    }

    @Test
    public void testUpdateCountShorthandPass() {
        new sqlx_expect().process(null, execResult(2, 1), P("2"));
    }

    @Test
    public void testUpdateCountFail() {
        expectFail(execResult(1, 1), "e.cmd.sqlx_expect.fail", P("updateCount", "2"));
    }

    @Test
    public void testBatchTotalPass() {
        new sqlx_expect().process(null, execResult(2, 3), P("batchTotal", "3"));
    }

    @Test
    public void testLastResultPreferred() {
        SqlxContext fc = execResult(0, 0);
        SqlExecResult last = new SqlExecResult();
        last.updateCount = 2;
        fc.lastResult = last;
        new sqlx_expect().process(null, fc, P("updateCount", "2"));
    }

    @Test
    public void testLastResultOverridesAccumulated() {
        SqlxContext fc = execResult(2, 2);
        SqlExecResult last = new SqlExecResult();
        last.updateCount = 0;
        fc.lastResult = last;
        expectFail(fc, "e.cmd.sqlx_expect.fail", P("updateCount", "2"));
    }

    @Test
    public void testRowCountPass() {
        new sqlx_expect().process(null, rows(1), P("rowCount", "1"));
    }

    @Test
    public void testNoResult() {
        expectFail(new SqlxContext(), "e.cmd.sqlx_expect.noResult", P("1"));
    }

    @Test
    public void testBadField() {
        expectFail(execResult(1, 1), "e.cmd.sqlx_expect.badField", P("nope", "1"));
    }

    @Test
    public void testBadValue() {
        expectFail(execResult(1, 1), "e.cmd.sqlx_expect.badValue", P("updateCount", "x"));
    }

    @Test
    public void testWrongResultType() {
        expectFail(execResult(1, 1), "e.cmd.sqlx_expect.badResult", P("rowCount", "1"));
    }

    @Test
    public void testTooManyArgs() {
        expectFail(execResult(1, 1), "e.cmd.sqlx_expect.tooManyArgs", P("updateCount", "1", "extra"));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void testFilterRegistered() throws Exception {
        cmd_sqlx cmd = new cmd_sqlx();
        Field f = JvmFilterExecutor.class.getDeclaredField("hdls");
        f.setAccessible(true);
        Map<String, ?> hdls = (Map<String, ?>) f.get(cmd);
        assertTrue("sqlx_expect should be registered as @expect",
                   hdls.containsKey("expect"));
    }
}
