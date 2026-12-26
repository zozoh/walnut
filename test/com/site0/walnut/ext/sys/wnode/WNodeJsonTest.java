package com.site0.walnut.ext.sys.wnode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.nutz.json.Json;
import org.nutz.json.JsonFormat;
import org.nutz.lang.util.NutMap;
import org.nutz.web.ajax.AjaxReturn;

import com.site0.walnut.ext.sys.wnode.bean.WNodeInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodePingInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeWalnutInfo;
import com.site0.walnut.ext.sys.wnode.schema.WNodeColumnSchema;
import com.site0.walnut.ext.sys.wnode.schema.WNodeIndexSchema;

/**
 * 契约字段名（连字符）的 JSON 序列化形状。
 */
public class WNodeJsonTest {

    @Test
    public void test_ping_json_shape() {
        WNodeWalnutInfo walnut = new WNodeWalnutInfo("16.44", "DEV");
        WNodePingInfo ping = new WNodePingInfo("2026-12-19T08:00:00Z", walnut);
        String json = Json.toJson(ping, JsonFormat.compact());
        assertEquals("{\"serverTime\":\"2026-12-19T08:00:00Z\","
                     + "\"walnut\":{\"version\":\"16.44\",\"alias\":\"DEV\"}}",
                     json);
    }

    @Test
    public void test_info_json_names() {
        WNodeInfo info = new WNodeInfo();
        info.setProtocol("WN-NODE-INFO/1");
        info.setLayoutFingerprint("fp-1");
        info.setInitAt("2026-12-19T08:00:00");
        info.setOwner(new NutMap("nm", "demo"));
        AjaxReturn check = new AjaxReturn();
        check.setOk(true);
        check.setData(new NutMap("ls-mailbox", true));
        info.setCheckDomain(check);

        String json = Json.toJson(info, JsonFormat.compact());
        assertTrue(json, json.contains("\"layout-fingerprint\":\"fp-1\""));
        assertTrue(json, json.contains("\"init-at\":\"2026-12-19T08:00:00\""));
        assertTrue(json, json.contains("\"check-domain\":{\"ok\":true"));
        assertFalse(json, json.contains("layoutFingerprint"));
        assertFalse(json, json.contains("initAt"));
        assertFalse(json, json.contains("checkDomain"));
    }

    @Test
    public void test_column_json_names() {
        WNodeColumnSchema col = new WNodeColumnSchema();
        col.setName("status");
        col.setType("VARCHAR(32)");
        col.setNotNull(true);
        col.setDefaultValue("'new'");
        col.setExtra("DEFAULT_GENERATED");

        String json = Json.toJson(col, JsonFormat.compact());
        NutMap map = Json.fromJson(NutMap.class, json);
        assertEquals("status", map.getString("name"));
        assertEquals("VARCHAR(32)", map.getString("type"));
        assertTrue(map.getBoolean("notNull"));
        assertEquals("'new'", map.getString("default"));
        assertEquals("DEFAULT_GENERATED", map.getString("extra"));
        assertFalse(map.containsKey("defaultValue"));
    }

    @Test
    public void test_index_unique_false_is_kept() {
        WNodeIndexSchema idx = new WNodeIndexSchema();
        idx.setName("idx_group");
        idx.setUnique(false);
        List<String> cols = new ArrayList<>();
        cols.add("group_id");
        idx.setColumns(cols);

        String json = Json.toJson(idx, JsonFormat.compact());
        NutMap map = Json.fromJson(NutMap.class, json);
        assertFalse(map.getBoolean("unique"));
        assertEquals("idx_group", map.getString("name"));
    }

}
