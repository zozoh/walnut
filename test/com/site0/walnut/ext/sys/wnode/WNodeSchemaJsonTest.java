package com.site0.walnut.ext.sys.wnode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import com.site0.walnut.ext.sys.wnode.schema.WNodeColumnSchema;
import com.site0.walnut.ext.sys.wnode.schema.WNodeIndexSchema;
import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaDefinition;
import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaJson;
import com.site0.walnut.ext.sys.wnode.schema.WNodeTableSchema;
import com.site0.walnut.ext.sys.wnode.schema.WNodeViewSchema;

/**
 * 标准 schema 描述对象的规范 JSON（也是 ~/.dao/schema-cache/*.schema.json 的内容）。
 */
public class WNodeSchemaJsonTest {

    private WNodeSchemaDefinition sample() {
        WNodeSchemaDefinition def = new WNodeSchemaDefinition();
        def.setDefaultCharset("utf8mb4");
        def.setDefaultCollation("utf8mb4_0900_ai_ci");
        def.setDefaultEngine("InnoDB");

        WNodeTableSchema table = new WNodeTableSchema();
        table.setName("user");

        WNodeColumnSchema id = new WNodeColumnSchema();
        id.setName("id");
        id.setType("VARCHAR(32)");
        id.setNotNull(true);
        id.setExtra("auto_increment");

        WNodeColumnSchema name = new WNodeColumnSchema();
        name.setName("name");
        name.setType("VARCHAR(64)");
        name.setDefaultValue("'anon'");

        WNodeColumnSchema gid = new WNodeColumnSchema();
        gid.setName("group_id");
        gid.setType("VARCHAR(32)");
        gid.setNotNull(Boolean.FALSE);

        List<WNodeColumnSchema> cols = new ArrayList<>();
        cols.add(id);
        cols.add(name);
        cols.add(gid);
        table.setColumns(cols);

        WNodeIndexSchema pk = new WNodeIndexSchema();
        pk.setName("PRIMARY");
        pk.setUnique(true);
        pk.setColumns(Arrays.asList("id"));

        WNodeIndexSchema idx = new WNodeIndexSchema();
        idx.setName("idx_name");
        idx.setUnique(false);
        idx.setColumns(Arrays.asList("name"));
        table.setIndexes(Arrays.asList(pk, idx));

        WNodeViewSchema view = new WNodeViewSchema("v_user",
                                                   "CREATE VIEW v_user AS select 1");
        def.getTables().add(table);
        def.getViews().add(view);
        return def;
    }

    @Test
    public void test_canonical_json() {
        String expected = "{"
                          + "\"defaultCharset\":\"utf8mb4\","
                          + "\"defaultCollation\":\"utf8mb4_0900_ai_ci\","
                          + "\"defaultEngine\":\"InnoDB\","
                          + "\"tables\":[{"
                          + "\"columns\":["
                          + "{\"extra\":\"auto_increment\",\"name\":\"id\",\"notNull\":true,\"type\":\"VARCHAR(32)\"},"
                          + "{\"default\":\"'anon'\",\"name\":\"name\",\"type\":\"VARCHAR(64)\"},"
                          + "{\"name\":\"group_id\",\"type\":\"VARCHAR(32)\"}"
                          + "],"
                          + "\"foreignKeys\":[],"
                          + "\"indexes\":["
                          + "{\"columns\":[\"id\"],\"name\":\"PRIMARY\",\"unique\":true},"
                          + "{\"columns\":[\"name\"],\"name\":\"idx_name\",\"unique\":false}"
                          + "],"
                          + "\"name\":\"user\""
                          + "}],"
                          + "\"views\":[{\"createSql\":\"CREATE VIEW v_user AS select 1\",\"name\":\"v_user\"}]"
                          + "}";

        String json = WNodeSchemaJson.canonicalJson(sample());
        assertEquals(expected, json);
    }

    @Test
    public void test_canonical_bytes_and_sha1() throws Exception {
        WNodeSchemaDefinition def = sample();
        String json = WNodeSchemaJson.canonicalJson(def);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        assertTrue(Arrays.equals(bytes, WNodeSchemaJson.canonicalBytes(def)));

        MessageDigest md = MessageDigest.getInstance("SHA-1");
        byte[] digest = md.digest(bytes);
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) {
            sb.append(String.format("%02x", b & 0xff));
        }
        assertEquals(sb.toString(), WNodeSchemaJson.sha1(def));
        assertEquals(sb.toString(), WNodeSchemaJson.sha1(bytes));
    }

    @Test
    public void test_optional_fields_are_omitted() {
        String json = WNodeSchemaJson.canonicalJson(sample());
        assertFalse(json, json.contains("\"engine\""));
        assertFalse(json, json.contains("\"charset\""));
        assertFalse(json, json.contains("\"collation\""));
        assertFalse(json, json.contains("\"notNull\":false"));
        assertFalse(json, json.contains("\"default\":null"));
    }

    @Test
    public void test_empty_arrays_are_kept() {
        String json = WNodeSchemaJson.canonicalJson(new WNodeSchemaDefinition());
        assertEquals("{\"tables\":[],\"views\":[]}", json);
    }

}
