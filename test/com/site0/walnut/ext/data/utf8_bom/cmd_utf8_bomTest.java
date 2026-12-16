package com.site0.walnut.ext.data.utf8_bom;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.Test;

import com.site0.walnut.BaseBoxTest;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.io.WnRace;
import com.site0.walnut.util.Wn;

/**
 * bunya#126 / walnut#512：utf8_bom 命令行为
 */
public class cmd_utf8_bomTest extends BaseBoxTest {

    private WnObj writeFile(String path, byte[] bytes) {
        String aph = Wn.normalizeFullPath(path, se);
        WnObj o = io.create(null, aph, WnRace.FILE);
        io.writeBytes(o, bytes);
        return o;
    }

    private byte[] readFile(String path) {
        String aph = Wn.normalizeFullPath(path, se);
        return io.readBytes(io.check(null, aph));
    }

    @Test
    public void add_when_missing() {
        String path = "~/no_bom.txt";
        writeFile(path, "hello".getBytes(StandardCharsets.UTF_8));

        box.run("utf8_bom -add " + path);

        assertArrayEquals(new byte[]{(byte) 0xEF,
                                     (byte) 0xBB,
                                     (byte) 0xBF,
                                     'h',
                                     'e',
                                     'l',
                                     'l',
                                     'o'},
                          readFile(path));
        assertTrue(outs(), outs().contains("已经添加完成 BOM"));
        assertEquals("", terrs());
    }

    @Test
    public void skip_when_present() {
        String path = "~/has_bom.txt";
        byte[] raw = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'h', 'i'};
        writeFile(path, raw);

        box.run("utf8_bom -add " + path);

        assertArrayEquals(raw, readFile(path));
        assertTrue(outs(), outs().contains("已存在 BOM，跳过"));
        assertEquals("", terrs());
    }

    @Test
    public void quiet_is_silent() {
        String path = "~/quiet_bom.txt";
        writeFile(path, "hi".getBytes(StandardCharsets.UTF_8));

        box.run("utf8_bom -add " + path + " -quiet");

        assertArrayEquals(new byte[]{(byte) 0xEF,
                                     (byte) 0xBB,
                                     (byte) 0xBF,
                                     'h',
                                     'i'},
                          readFile(path));
        assertEquals("", outs());
        assertEquals("", terrs());
    }

    @Test
    public void reject_directory() {
        String path = "~/bom_dir";
        String aph = Wn.normalizeFullPath(path, se);
        io.create(null, aph, WnRace.DIR);

        box.run("utf8_bom -add " + path);

        assertFalse("命令应存在并报目录错误", terrs().contains("e.cmd.notfound"));
        assertTrue("目标是目录应报错", !terrs().isEmpty());
        assertEquals("", outs());
    }
}
