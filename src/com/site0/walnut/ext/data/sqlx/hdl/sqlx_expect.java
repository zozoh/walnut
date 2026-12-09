package com.site0.walnut.ext.data.sqlx.hdl;

import java.util.List;

import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.data.sqlx.SqlxContext;
import com.site0.walnut.ext.data.sqlx.SqlxFilter;
import com.site0.walnut.ext.data.sqlx.processor.SqlExecResult;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.util.ZParams;

/**
 * 断言最近一次 @exec / @query 的结果。
 *
 * <pre>
 * @expect [field] &lt;value&gt;
 *   field: updateCount（默认）| batchTotal | rowCount
 * </pre>
 *
 * 不匹配时抛 {@code e.cmd.sqlx_expect.fail}；在 {@code @trans} 内由
 * {@code cmd_sqlx} 统一回滚。
 */
public class sqlx_expect extends SqlxFilter {

    @Override
    protected void process(WnSystem sys, SqlxContext fc, ZParams params) {
        String a0 = params.val(0);
        String a1 = params.val(1);
        String a2 = params.val(2);

        if (null == a0) {
            throw Er.create("e.cmd.sqlx_expect.noValue");
        }
        if (null != a2) {
            throw Er.create("e.cmd.sqlx_expect.tooManyArgs");
        }

        // 单参数：@expect 2 → updateCount == 2
        String field = "updateCount";
        String expectedText = a0;
        if (null != a1) {
            field = a0;
            expectedText = a1;
        }

        int expected;
        try {
            expected = Integer.parseInt(expectedText.trim());
        }
        catch (NumberFormatException e) {
            throw Er.create("e.cmd.sqlx_expect.badValue", expectedText);
        }

        Object result = null != fc.lastResult ? fc.lastResult : fc.result;
        if (null == result) {
            throw Er.create("e.cmd.sqlx_expect.noResult", field);
        }

        int actual;
        String f = field.toLowerCase();
        if ("updatecount".equals(f) || "batchtotal".equals(f)) {
            if (!(result instanceof SqlExecResult)) {
                throw Er.create("e.cmd.sqlx_expect.badResult", field);
            }
            SqlExecResult re = (SqlExecResult) result;
            actual = "updatecount".equals(f) ? re.updateCount : re.batchTotal;
        }
        else if ("rowcount".equals(f)) {
            if (!(result instanceof List<?>)) {
                throw Er.create("e.cmd.sqlx_expect.badResult", field);
            }
            actual = ((List<?>) result).size();
        }
        else {
            throw Er.create("e.cmd.sqlx_expect.badField", field);
        }

        if (actual != expected) {
            NutMap reason = new NutMap();
            reason.put("field", field);
            reason.put("expected", expected);
            reason.put("actual", actual);
            throw Er.create("e.cmd.sqlx_expect.fail", reason);
        }
    }

}
