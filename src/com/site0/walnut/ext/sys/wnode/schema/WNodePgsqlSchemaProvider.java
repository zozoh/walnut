package com.site0.walnut.ext.sys.wnode.schema;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.site0.walnut.util.Ws;

/**
 * PostgreSQL 方言的 schema 查询实现。
 *
 * <p>
 * 元数据来自 {@code pg_catalog}；视图的建视图语句由 {@code pg_get_viewdef} 拼出。
 * PG 没有表存储引擎，{@code defaultEngine} 为 {@code null}。只查当前 schema
 * （{@code current_schema()}，通常就是 JDBC {@code currentSchema} 指定的 schema）。
 * </p>
 */
public class WNodePgsqlSchemaProvider extends AbstractWNodeSchemaProvider {

    @Override
    public String getType() {
        return "postgresql";
    }

    @Override
    protected void loadDatabaseDefaults(Connection conn,
                                        WNodeSchemaDefinition definition) throws SQLException {
        String sql = "SELECT pg_encoding_to_char(encoding), datcollate"
                     + " FROM pg_catalog.pg_database WHERE datname = current_database()";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            if (rs.next()) {
                definition.setDefaultCharset(rs.getString(1));
                definition.setDefaultCollation(rs.getString(2));
            }
        }
    }

    @Override
    protected List<WNodeTableSchema> loadTables(Connection conn,
                                                WNodeSchemaDefinition definition)
            throws SQLException {
        Map<String, WNodeTableSchema> tables = new LinkedHashMap<>();
        String sql = "SELECT table_name FROM information_schema.tables"
                     + " WHERE table_schema = current_schema()"
                     + "   AND table_type = 'BASE TABLE'"
                     + " ORDER BY table_name";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                WNodeTableSchema table = new WNodeTableSchema();
                table.setName(rs.getString(1));
                tables.put(table.getName(), table);
            }
        }

        // 字段，保持 ordinal_position 顺序；类型用 format_type 拿到完整修饰
        sql = "SELECT c.table_name, c.column_name, c.is_nullable, c.column_default,"
              + " c.collation_name, format_type(a.atttypid, a.atttypmod) AS column_type"
              + " FROM information_schema.columns c"
              + " JOIN pg_catalog.pg_namespace n ON n.nspname = c.table_schema"
              + " JOIN pg_catalog.pg_class cl ON cl.relnamespace = n.oid"
              + "   AND cl.relname = c.table_name AND cl.relkind = 'r'"
              + " JOIN pg_catalog.pg_attribute a ON a.attrelid = cl.oid"
              + "   AND a.attname = c.column_name AND a.attnum > 0 AND NOT a.attisdropped"
              + " WHERE c.table_schema = current_schema()"
              + " ORDER BY c.table_name, c.ordinal_position";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                WNodeTableSchema table = tables.get(rs.getString("table_name"));
                if (null == table) {
                    continue;
                }
                WNodeColumnSchema col = new WNodeColumnSchema();
                col.setName(rs.getString("column_name"));
                col.setType(rs.getString("column_type"));
                if ("NO".equalsIgnoreCase(rs.getString("is_nullable"))) {
                    col.setNotNull(Boolean.TRUE);
                }
                String defaultValue = rs.getString("column_default");
                if (null != defaultValue) {
                    col.setDefaultValue(defaultValue);
                }
                String collation = rs.getString("collation_name");
                if (!Ws.isBlank(collation)
                    && !collation.equalsIgnoreCase(definition.getDefaultCollation())) {
                    col.setCollation(collation);
                }
                table.getColumns().add(col);
            }
        }

        // 索引：indkey 的顺序就是索引内列的顺序；主键统一命名为 PRIMARY
        Map<String, Map<String, WNodeIndexSchema>> indexMap = new LinkedHashMap<>();
        sql = "SELECT t.relname AS table_name, i.relname AS index_name,"
              + " x.indisunique AS is_unique, x.indisprimary AS is_primary,"
              + " a.attname AS column_name, k.ord"
              + " FROM pg_catalog.pg_class t"
              + " JOIN pg_catalog.pg_namespace n ON n.oid = t.relnamespace"
              + " JOIN pg_catalog.pg_index x ON x.indrelid = t.oid"
              + " JOIN pg_catalog.pg_class i ON i.oid = x.indexrelid"
              + " CROSS JOIN LATERAL unnest(x.indkey::int2[]) WITH ORDINALITY AS k(attnum, ord)"
              + " LEFT JOIN pg_catalog.pg_attribute a"
              + "   ON a.attrelid = t.oid AND a.attnum = k.attnum"
              + " WHERE n.nspname = current_schema() AND t.relkind = 'r'"
              + " ORDER BY t.relname, i.relname, k.ord";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String tableName = rs.getString("table_name");
                if (!tables.containsKey(tableName)) {
                    continue;
                }
                String indexName = rs.getString("index_name");
                boolean primary = rs.getBoolean("is_primary");
                if (primary) {
                    indexName = "PRIMARY";
                }
                Map<String, WNodeIndexSchema> indexes = indexMap.computeIfAbsent(tableName,
                                                                               k -> new LinkedHashMap<>());
                WNodeIndexSchema idx = indexes.get(indexName);
                if (null == idx) {
                    idx = new WNodeIndexSchema();
                    idx.setName(indexName);
                    idx.setUnique(rs.getBoolean("is_unique"));
                    indexes.put(indexName, idx);
                }
                String col = rs.getString("column_name");
                if (null != col) {
                    idx.getColumns().add(col);
                }
            }
        }
        for (Map.Entry<String, Map<String, WNodeIndexSchema>> en : indexMap.entrySet()) {
            WNodeTableSchema table = tables.get(en.getKey());
            List<WNodeIndexSchema> indexes = new ArrayList<>(en.getValue().values());
            indexes.sort(Comparator.comparing(WNodeIndexSchema::getName));
            table.setIndexes(indexes);
        }

        // 外键
        Map<String, Map<String, WNodeForeignKeySchema>> fkMap = new LinkedHashMap<>();
        sql = "SELECT t.relname AS table_name, c.conname AS constraint_name,"
              + " a.attname AS column_name, rt.relname AS ref_table,"
              + " ra.attname AS ref_column, c.confupdtype AS update_code,"
              + " c.confdeltype AS delete_code"
              + " FROM pg_catalog.pg_constraint c"
              + " JOIN pg_catalog.pg_class t ON t.oid = c.conrelid"
              + " JOIN pg_catalog.pg_namespace n ON n.oid = t.relnamespace"
              + " JOIN pg_catalog.pg_class rt ON rt.oid = c.confrelid"
              + " CROSS JOIN LATERAL unnest(c.conkey::int2[]) WITH ORDINALITY AS k(attnum, ord)"
              + " JOIN pg_catalog.pg_attribute a"
              + "   ON a.attrelid = t.oid AND a.attnum = k.attnum"
              + " JOIN pg_catalog.pg_attribute ra"
              + "   ON ra.attrelid = c.confrelid AND ra.attnum = c.confkey[k.ord]"
              + " WHERE c.contype = 'f' AND n.nspname = current_schema()"
              + " ORDER BY t.relname, c.conname, k.ord";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String tableName = rs.getString("table_name");
                if (!tables.containsKey(tableName)) {
                    continue;
                }
                String fkName = rs.getString("constraint_name");
                Map<String, WNodeForeignKeySchema> fks = fkMap.computeIfAbsent(tableName,
                                                                              k -> new LinkedHashMap<>());
                WNodeForeignKeySchema fk = fks.get(fkName);
                if (null == fk) {
                    fk = new WNodeForeignKeySchema();
                    fk.setName(fkName);
                    fk.setOnUpdate(actionName(rs.getString("update_code")));
                    fk.setOnDelete(actionName(rs.getString("delete_code")));
                    WNodeForeignKeyRef ref = new WNodeForeignKeyRef();
                    ref.setTable(rs.getString("ref_table"));
                    fk.setReferences(ref);
                    fks.put(fkName, fk);
                }
                String col = rs.getString("column_name");
                if (null != col) {
                    fk.getColumns().add(col);
                }
                String refCol = rs.getString("ref_column");
                if (null != refCol) {
                    fk.getReferences().getColumns().add(refCol);
                }
            }
        }
        for (Map.Entry<String, Map<String, WNodeForeignKeySchema>> en : fkMap.entrySet()) {
            WNodeTableSchema table = tables.get(en.getKey());
            List<WNodeForeignKeySchema> fks = new ArrayList<>(en.getValue().values());
            fks.sort(Comparator.comparing(WNodeForeignKeySchema::getName));
            table.setForeignKeys(fks);
        }

        return new ArrayList<>(tables.values());
    }

    @Override
    protected List<WNodeViewSchema> loadViews(Connection conn,
                                              WNodeSchemaDefinition definition) throws SQLException {
        List<WNodeViewSchema> views = new ArrayList<>();
        String sql = "SELECT c.relname, pg_get_viewdef(c.oid, true)"
                     + " FROM pg_catalog.pg_class c"
                     + " JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace"
                     + " WHERE c.relkind = 'v' AND n.nspname = current_schema()"
                     + " ORDER BY c.relname";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String name = rs.getString(1);
                String def = rs.getString(2);
                String quoted = "\"" + name.replace("\"", "\"\"") + "\"";
                String createSql = "CREATE VIEW " + quoted + " AS\n" + def;
                views.add(new WNodeViewSchema(name, createSql));
            }
        }
        return views;
    }

    private static String actionName(String code) {
        if (null == code || code.isEmpty()) {
            return null;
        }
        switch (code.charAt(0)) {
            case 'c':
                return "CASCADE";
            case 'r':
                return "RESTRICT";
            case 'n':
                return "SET NULL";
            case 'd':
                return "SET DEFAULT";
            case 'a':
                return "NO ACTION";
            default:
                return code;
        }
    }

}
