package com.site0.walnut.ext.data.o.hdl;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.BaseBoxTest;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.io.WnRace;
import com.site0.walnut.util.Wn;

/**
 * cmd_o @create 的 -upsert 契约测试
 *
 * 目标契约见 man/zh_cn/cmd_o_create.md 与 issue #520：
 * - 不存在时创建；存在时以 nm 判断并覆盖传入的 meta 字段（保留 id，不先删再建）
 * - -race 对 Meta 仅作为新建时的默认值：未显式传 -race 时，不应拿默认 FILE 去冲撞已存在 DIR 对象
 * - Meta 的 nm 含相对路径（如 dir/abc.txt）时，按路径定位对象，节点 nm 仍为末段文件名
 */
public class o_createTest extends BaseBoxTest {

    private WnObj parentDir(String nm) {
        String aph = Wn.normalizeFullPath("~/" + nm, se);
        return io.create(null, aph, WnRace.DIR);
    }

    @Test
    public void upsert_creates_when_absent() {
        WnObj dir = parentDir("up_new_dir");
        box.run("o @create -p " + dir.path() + " -upsert '{nm:\"u1.txt\", age:1}'");

        assertEquals("", terrs());
        WnObj o = io.fetch(dir, "u1.txt");
        assertEquals(1, o.getInt("age"));
    }

    @Test
    public void upsert_overwrites_given_meta_fields() {
        WnObj dir = parentDir("up_meta_dir");
        WnObj origin = io.create(null, Wn.normalizeFullPath(dir.path() + "/u2.txt", se), WnRace.FILE);
        NutMap meta = new NutMap();
        meta.put("age", 1);
        meta.put("color", "blue");
        io.appendMeta(origin, meta);

        box.run("o @create -p " + dir.path() + " -upsert '{nm:\"u2.txt\", age:2, extra:\"new\"}'");

        assertEquals("", terrs());
        WnObj o = io.check(null, Wn.normalizeFullPath(dir.path() + "/u2.txt", se));
        assertEquals("upsert 应更新已有对象而非换 id 重建", origin.id(), o.id());
        assertEquals(2, o.getInt("age"));
        assertEquals("new", o.getString("extra"));
    }

    @Test
    public void upsert_without_explicit_race_does_not_clash_existing_dir() {
        WnObj dir = parentDir("up_race_dir");
        WnObj existingDir = io.create(dir, "u3sub", WnRace.DIR);

        box.run("o @create -p " + dir.path() + " -upsert '{nm:\"u3sub\", color:\"red\"}'");

        assertEquals("未显式传 -race 时不应拿默认 FILE 冲撞已存在 DIR", "", terrs());
        WnObj o = io.check(null, Wn.normalizeFullPath(dir.path() + "/u3sub", se));
        assertEquals(existingDir.id(), o.id());
        assertEquals(WnRace.DIR, o.race());
        assertEquals("red", o.getString("color"));
    }

    @Test
    public void upsert_meta_nm_with_relative_path_keeps_leaf_name() {
        WnObj dir = parentDir("up_path_dir");
        io.create(null, Wn.normalizeFullPath(dir.path() + "/sub", se), WnRace.DIR);
        io.create(null, Wn.normalizeFullPath(dir.path() + "/sub/abc.txt", se), WnRace.FILE);

        box.run("o @create -p " + dir.path() + " -upsert '{nm:\"sub/abc.txt\", age:9}'");

        assertEquals("", terrs());
        WnObj leaf = io.check(null, Wn.normalizeFullPath(dir.path() + "/sub/abc.txt", se));
        assertEquals("节点 nm 应是末段文件名，而不是带斜杠的路径串", "abc.txt", leaf.getString("nm"));
        assertEquals(9, leaf.getInt("age"));
    }
}
