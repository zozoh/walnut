package com.site0.walnut.ext.data.o;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.nutz.json.Json;

import com.site0.walnut.BaseBoxTest;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.io.WnRace;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.ZParams;

/**
 * cmd_o 顶层参数契约测试：-noexists
 *
 * 目标契约见 man/zh_cn/cmd_o.md 与 issue #520：
 * - 不传 -noexists：路径不存在时默认抛错（e.io.noexist）
 * - -noexists null：不存在的路径在上下文中标记为 null
 * - -noexists ignore：忽略不存在的路径
 * - -noexists 不带参数（在段末或后接其他选项）：默认按 ignore 处理
 */
public class cmd_oTest extends BaseBoxTest {

    private String newRealObj(String nm) {
        String aph = Wn.normalizeFullPath("~/" + nm, se);
        io.create(null, aph, WnRace.FILE);
        return aph;
    }

    @Test
    public void default_throws_when_path_missing() {
        String miss = Wn.normalizeFullPath("~/cmd_o_ne_miss_default", se);
        box.run("o " + miss + " @json -l -cqn");

        assertTrue("不传 -noexists 应抛 e.io.noexist，实际 stderr=" + terrs(),
                   terrs().contains("e.io.noexist"));
    }

    @Test
    public void explicit_null_marks_missing_as_null() {
        String real = newRealObj("ne_null_real.txt");
        String miss = Wn.normalizeFullPath("~/ne_null_miss", se);

        // 解析层：null 应作为 -noexists 的值被消费，而不是混进位置参数 vals
        ZParams ps = new cmd_o().parseParams(new String[]{miss, real, "-noexists", "null"});
        assertEquals("null", ps.getString("noexists"));
        assertTrue("vals 不应混入选项值", Arrays.equals(new String[]{miss, real}, ps.vals));

        box.run("o " + miss + " " + real + " -noexists null @json -l -cqn");

        assertEquals("stderr=" + terrs(), "", terrs());
        List<?> arr = Json.fromJson(List.class, touts());
        assertEquals("输出=" + touts(), 2, arr.size());
        assertEquals(null, arr.get(0));
        assertEquals("ne_null_real.txt", ((Map<?, ?>) arr.get(1)).get("nm"));
    }

    @Test
    public void explicit_ignore_skips_missing() {
        String real = newRealObj("ne_ignore_real.txt");
        String miss = Wn.normalizeFullPath("~/ne_ignore_miss", se);

        ZParams ps = new cmd_o().parseParams(new String[]{miss, real, "-noexists", "ignore"});
        assertEquals("ignore", ps.getString("noexists"));
        assertTrue("vals 不应混入选项值", Arrays.equals(new String[]{miss, real}, ps.vals));

        box.run("o " + miss + " " + real + " -noexists ignore @json -l -cqn");

        assertEquals("stderr=" + terrs(), "", terrs());
        List<?> arr = Json.fromJson(List.class, touts());
        assertEquals("输出=" + touts(), 1, arr.size());
        assertEquals("ne_ignore_real.txt", ((Map<?, ?>) arr.get(0)).get("nm"));
    }

    @Test
    public void bare_flag_before_option_defaults_to_ignore() {
        String real = newRealObj("ne_bare_opt_real.txt");
        String miss = Wn.normalizeFullPath("~/ne_bare_opt_miss", se);

        box.run("o " + miss + " " + real + " -noexists -l @json -cqn");

        assertEquals("stderr=" + terrs(), "", terrs());
        List<?> arr = Json.fromJson(List.class, touts());
        assertEquals("-noexists 后接选项（无参）应默认按 ignore 处理", 1, arr.size());
        assertEquals("ne_bare_opt_real.txt", ((Map<?, ?>) arr.get(0)).get("nm"));
    }

    @Test
    public void bare_flag_at_segment_end_defaults_to_ignore() {
        String real = newRealObj("ne_bare_end_real.txt");
        String miss = Wn.normalizeFullPath("~/ne_bare_end_miss", se);

        box.run("o " + miss + " " + real + " -noexists @json -l -cqn");

        assertEquals("stderr=" + terrs(), "", terrs());
        List<?> arr = Json.fromJson(List.class, touts());
        assertEquals("-noexists 在顶层参数段末尾（无参）应默认按 ignore 处理", 1, arr.size());
        assertEquals("ne_bare_end_real.txt", ((Map<?, ?>) arr.get(0)).get("nm"));
    }

    @Test
    public void explicit_null_works_in_default_output_and_key_filter() {
        String real = newRealObj("ne_null_out_real.txt");
        String miss = Wn.normalizeFullPath("~/ne_null_out_miss", se);

        // 默认输出（autoPath=true，内部会调 o.path()）不应因 null 占位 NPE
        box.run("o " + miss + " " + real + " -noexists null -cqn");
        assertEquals("stderr=" + terrs(), "", terrs());
        List<?> arr1 = Json.fromJson(List.class, touts());
        assertEquals(2, arr1.size());
        assertEquals(null, arr1.get(0));

        // 带字段过滤的 @json 也不应因 null 占位 NPE
        cleanOutputAndErr();
        box.run("o " + miss + " " + real + " -noexists null @json -l -cqn '^(nm)$'");
        assertEquals("stderr=" + terrs(), "", terrs());
        List<?> arr2 = Json.fromJson(List.class, touts());
        assertEquals(2, arr2.size());
        assertEquals(null, arr2.get(0));
        assertEquals("ne_null_out_real.txt", ((Map<?, ?>) arr2.get(1)).get("nm"));
    }
}
