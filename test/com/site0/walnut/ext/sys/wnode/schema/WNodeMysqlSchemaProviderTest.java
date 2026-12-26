package com.site0.walnut.ext.sys.wnode.schema;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;

import org.junit.Test;

import com.site0.walnut.ext.sys.wnode.schema.WNodeColumnSchema;
import com.site0.walnut.ext.sys.wnode.schema.WNodeForeignKeySchema;
import com.site0.walnut.ext.sys.wnode.schema.WNodeIndexSchema;
import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaDefinition;
import com.site0.walnut.ext.sys.wnode.schema.WNodeTableSchema;
import com.site0.walnut.ext.sys.wnode.schema.WNodeViewSchema;
import com.site0.walnut.util.WnConfig;

/**
 * MySQL 方言 schema 查询的实测（使用 test.properties 里的 JDBC 测试库）。
 *
 * <p>在测试库里建一组临时表/视图，读回 schema 校验后再删掉。</p>
 */
public class WNodeMysqlSchemaProviderTest {

    private Connection open() throws Exception {
        WnConfig conf = new WnConfig("test.properties");
        String url = conf.get("jdbc-url");
        String usr = conf.get("jdbc-username");
        String pwd = conf.get("jdbc-password");
        return DriverManager.getConnection(url, usr, pwd);
    }

    private void dropAll(Statement st) throws Exception {
        st.execute("DROP VIEW IF EXISTS wn_ut_view");
        st.execute("DROP TABLE IF EXISTS wn_ut_user");
        st.execute("DROP TABLE IF EXISTS wn_ut_group");
    }

    @Test
    public void test_load_mysql_schema() throws Exception {
        try (Connection conn = open(); Statement st = conn.createStatement()) {
            dropAll(st);
            st.execute("CREATE TABLE wn_ut_group ("
                       + "id VARCHAR(10) NOT NULL,"
                       + "PRIMARY KEY (id)"
                       + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            st.execute("CREATE TABLE wn_ut_user ("
                       + "id VARCHAR(32) NOT NULL,"
                       + "group_id VARCHAR(10),"
                       + "name VARCHAR(64) NOT NULL DEFAULT 'anon',"
                       + "age INT UNSIGNED NOT NULL DEFAULT 0,"
                       + "status ENUM('a','b') NOT NULL DEFAULT 'a',"
                       + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                       + "PRIMARY KEY (id),"
                       + "KEY idx_group (group_id),"
                       + "UNIQUE KEY uk_name (name),"
                       + "CONSTRAINT fk_wn_ut_user_group FOREIGN KEY (group_id) "
                       + "REFERENCES wn_ut_group (id) ON DELETE CASCADE ON UPDATE RESTRICT"
                       + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            st.execute("CREATE VIEW wn_ut_view AS SELECT id, name FROM wn_ut_user");

            WNodeSchemaDefinition def = new WNodeMysqlSchemaProvider().load(conn);
            assertNotNull(def);
            assertNotNull(def.getDefaultCharset());
            assertNotNull(def.getDefaultCollation());
            assertNotNull(def.getDefaultEngine());

            WNodeTableSchema table = null;
            for (WNodeTableSchema t : def.getTables()) {
                if ("wn_ut_user".equals(t.getName())) {
                    table = t;
                    break;
                }
            }
            assertNotNull("wn_ut_user not found in tables", table);

            List<WNodeColumnSchema> cols = table.getColumns();
            assertEquals(6, cols.size());
            assertEquals("id", cols.get(0).getName());
            assertEquals("VARCHAR(32)", cols.get(0).getType().toUpperCase());
            assertEquals(Boolean.TRUE, cols.get(0).getNotNull());
            assertEquals("group_id", cols.get(1).getName());
            assertFalse("nullable column should not be NOT NULL",
                        Boolean.TRUE.equals(cols.get(1).getNotNull()));

            WNodeColumnSchema name = cols.get(2);
            assertEquals("name", name.getName());
            assertEquals("'anon'", name.getDefaultValue());

            WNodeColumnSchema age = cols.get(3);
            assertEquals("age", age.getName());
            assertTrue(age.getType().toLowerCase().contains("unsigned"));
            assertEquals("0", age.getDefaultValue());

            WNodeColumnSchema status = cols.get(4);
            assertTrue(status.getType().toLowerCase().contains("enum("));
            assertEquals("'a'", status.getDefaultValue());

            WNodeColumnSchema updated = cols.get(5);
            assertTrue(updated.getDefaultValue().toUpperCase().contains("CURRENT_TIMESTAMP"));
            assertTrue(updated.getExtra().toLowerCase().contains("on update current_timestamp"));

            assertEquals(3, table.getIndexes().size());
            WNodeIndexSchema pk = table.getIndexes().get(0);
            assertEquals("PRIMARY", pk.getName());
            assertTrue(pk.isUnique());
            assertEquals(1, pk.getColumns().size());
            assertEquals("id", pk.getColumns().get(0));

            WNodeIndexSchema idxGroup = table.getIndexes().get(1);
            assertEquals("idx_group", idxGroup.getName());
            assertFalse(idxGroup.isUnique());
            assertEquals("group_id", idxGroup.getColumns().get(0));

            WNodeIndexSchema ukName = table.getIndexes().get(2);
            assertEquals("uk_name", ukName.getName());
            assertTrue(ukName.isUnique());
            assertEquals("name", ukName.getColumns().get(0));

            assertNotNull("foreign key fk_wn_ut_user_group not found",
                          findForeignKey(table, "fk_wn_ut_user_group"));
            WNodeForeignKeySchema fk = findForeignKey(table, "fk_wn_ut_user_group");
            assertEquals("group_id", fk.getColumns().get(0));
            assertEquals("wn_ut_group", fk.getReferences().getTable());
            assertEquals("id", fk.getReferences().getColumns().get(0));
            assertEquals("CASCADE", fk.getOnDelete());
            assertEquals("RESTRICT", fk.getOnUpdate());

            WNodeViewSchema view = null;
            for (WNodeViewSchema v : def.getViews()) {
                if ("wn_ut_view".equals(v.getName())) {
                    view = v;
                    break;
                }
            }
            assertNotNull("wn_ut_view not found in views", view);
            assertNotNull(view.getCreateSql());
            assertTrue(view.getCreateSql().contains("wn_ut_view"));
        }
        finally {
            try (Connection conn2 = open(); Statement st2 = conn2.createStatement()) {
                dropAll(st2);
            }
            catch (Exception ignored) {
                // 清理失败不改变主测试结果
            }
        }
    }

    private WNodeForeignKeySchema findForeignKey(WNodeTableSchema table, String name) {
        for (WNodeForeignKeySchema fk : table.getForeignKeys()) {
            if (name.equals(fk.getName())) {
                return fk;
            }
        }
        return null;
    }

}
