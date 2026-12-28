package com.site0.walnut.ext.data.o.hdl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.BaseBoxTest;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.io.WnRace;
import com.site0.walnut.util.Wn;

/**
 * cmd_o @remove 的契约测试：点路径 / 多路径 / -in / -dry / 保护键 / 不中断
 *
 * 目标契约见 man/zh_cn/cmd_o_remove.md
 */
public class o_removeTest extends BaseBoxTest {

    /**
     * 造一个带嵌套子文档的对象：
     *
     * color = "white"
     * pet = { name:"xiaobai", age:15, tags:["a","b"], info:{x:1, y:2} }
     */
    private String newObj(String nm) {
        String aph = Wn.normalizeFullPath("~/" + nm, se);
        WnObj o = io.create(null, aph, WnRace.FILE);

        NutMap info = new NutMap();
        info.put("x", 1);
        info.put("y", 2);

        NutMap pet = new NutMap();
        pet.put("name", "xiaobai");
        pet.put("age", 15);
        pet.put("tags", Arrays.asList("a", "b"));
        pet.put("info", info);

        NutMap meta = new NutMap();
        meta.put("color", "white");
        meta.put("pet", pet);

        io.appendMeta(o, meta);
        return aph;
    }

    private WnObj fresh(String aph) {
        return io.check(null, aph);
    }

    private NutMap petOf(WnObj o) {
        return o.getAs("pet", NutMap.class);
    }

    // 删顶层键
    @Test
    public void remove_top_key() {
        String aph = newObj("rm_top");
        box.run("o " + aph + " @remove color");

        WnObj o = fresh(aph);
        assertFalse("color 应被删掉", o.has("color"));
        assertTrue("pet 应保留", o.has("pet"));
        assertEquals("", terrs());
    }

    // 删子文档里的一层
    @Test
    public void remove_nested_key() {
        String aph = newObj("rm_nested");
        box.run("o " + aph + " @remove pet.age");

        NutMap pet = petOf(fresh(aph));
        assertFalse("pet.age 应被删掉", pet.has("age"));
        assertEquals("xiaobai", pet.get("name"));
        assertEquals("", terrs());
    }

    // 深层路径
    @Test
    public void remove_deep_path() {
        String aph = newObj("rm_deep");
        box.run("o " + aph + " @remove pet.info.x");

        NutMap info = petOf(fresh(aph)).getAs("info", NutMap.class);
        assertFalse("pet.info.x 应被删掉", info.has("x"));
        assertEquals(2, info.get("y"));
        assertEquals("", terrs());
    }

    // 一次删多条，且跨层级
    @Test
    public void remove_multi_paths() {
        String aph = newObj("rm_multi");
        box.run("o " + aph + " @remove pet.age color");

        WnObj o = fresh(aph);
        assertFalse("color 应被删掉", o.has("color"));
        NutMap pet = petOf(o);
        assertFalse("pet.age 应被删掉", pet.has("age"));
        assertEquals("xiaobai", pet.get("name"));
        assertEquals("", terrs());
    }

    // -in 切换操作根
    @Test
    public void switch_root_by_in() {
        String aph = newObj("rm_in");
        box.run("o " + aph + " @remove -in pet age tags");

        WnObj o = fresh(aph);
        assertTrue("color 不应被动到", o.has("color"));
        NutMap pet = petOf(o);
        assertTrue("pet 本身应保留", pet != null);
        assertFalse("pet.age 应被删掉", pet.has("age"));
        assertFalse("pet.tags 应被删掉", pet.has("tags"));
        assertEquals("xiaobai", pet.get("name"));
        assertEquals("", terrs());
    }

    // -dry 不写库，只报告命中
    @Test
    public void dry_run_changes_nothing() {
        String aph = newObj("rm_dry");
        box.run("o " + aph + " @remove pet.age -dry");

        assertTrue("演练不应改动 meta", petOf(fresh(aph)).has("age"));
        assertTrue("演练应在 stderr 报告命中", terrs().contains("[dry]"));
    }

    // 路径不存在：静默跳过，不报错
    @Test
    public void missing_path_is_silent() {
        String aph = newObj("rm_miss");
        box.run("o " + aph + " @remove nope.x");

        WnObj o = fresh(aph);
        assertTrue("color 不应被动到", o.has("color"));
        assertTrue("pet.age 不应被动到", petOf(o).has("age"));
        assertEquals("", terrs());
    }

    // 内置键受保护
    @Test
    public void protected_key_rejected() {
        String aph = newObj("rm_prot");
        box.run("o " + aph + " @remove id");

        assertTrue("应报受保护键错误", terrs().contains("e.o.remove.protected"));
        WnObj o = fresh(aph);
        assertEquals("rm_prot", o.get("nm"));
        assertTrue("pet.age 不应被动到", petOf(o).has("age"));
    }

    // 数组元素不支持：当作没删到，不报错也不改数据
    @Test
    public void path_through_array_is_noop() {
        String aph = newObj("rm_arr");
        box.run("o " + aph + " @remove pet.tags.0");

        assertEquals(Arrays.asList("a", "b"), petOf(fresh(aph)).get("tags"));
        assertEquals("", terrs());
    }

    // 删除要同步到上下文对象上，后续输出看到的是删后的样子
    @Test
    public void context_reflects_removal() {
        String aph = newObj("rm_ctx");
        box.run("o " + aph + " @remove pet.age @json '^(id|pet)$' -cqn");

        String json = touts();
        assertTrue(json, json.contains("xiaobai"));
        assertFalse(json, json.contains("age"));
    }
}
