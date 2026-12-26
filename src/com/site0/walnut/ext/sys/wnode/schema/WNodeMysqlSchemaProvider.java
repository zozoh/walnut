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
 * MySQL 方言的 schema 查询实现。
 *
 * <p>
 * 元数据来自 {@code information_schema}；视图取 {@code SHOW CREATE VIEW} 的语句原文。
 * MySQL 是默认实现。
 * </p>
 */
public class WNodeMysqlSchemaProvider extends AbstractWNodeSchemaProvider {

    @Override
    public String getType() {
        return "mysql";
    }

    @Override
    protected void loadDatabaseDefaults(Connection conn,
                                        WNodeSchemaDefinition definition) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT DEFAULT_CHARACTER_SET_NAME, DEFAULT_COLLATION_NAME"
                                            + " FROM information_schema.SCHEMATA"
                                            + " WHERE SCHEMA_NAME = DATABASE()")) {
            if (rs.next()) {
                definition.setDefaultCharset(rs.getString(1));
                definition.setDefaultCollation(rs.getString(2));
            }
        }
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT @@default_storage_engine")) {
            if (rs.next()) {
                definition.setDefaultEngine(rs.getString(1));
            }
        }
    }

    @Override
    protected List<WNodeTableSchema> loadTables(Connection conn,
                                                WNodeSchemaDefinition definition)
            throws SQLException {
        String defEngine = definition.getDefaultEngine();
        String defCharset = definition.getDefaultCharset();
        String defCollation = definition.getDefaultCollation();

        Map<String, WNodeTableSchema> tables = new LinkedHashMap<>();
        String sql = "SELECT t.TABLE_NAME, t.ENGINE, t.TABLE_COLLATION, c.CHARACTER_SET_NAME"
                     + " FROM information_schema.TABLES t"
                     + " LEFT JOIN information_schema.COLLATIONS c"
                     + "   ON c.COLLATION_NAME = t.TABLE_COLLATION"
                     + " WHERE t.TABLE_SCHEMA = DATABASE()"
                     + "   AND t.TABLE_TYPE = 'BASE TABLE'"
                     + " ORDER BY t.TABLE_NAME";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                WNodeTableSchema table = new WNodeTableSchema();
                String name = rs.getString("TABLE_NAME");
                table.setName(name);

                String engine = rs.getString("ENGINE");
                if (!Ws.isBlank(engine) && !engine.equalsIgnoreCase(defEngine)) {
                    table.setEngine(engine);
                }

                String charset = rs.getString("CHARACTER_SET_NAME");
                if (Ws.isBlank(charset)) {
                    charset = charsetOfCollation(rs.getString("TABLE_COLLATION"));
                }
                if (!Ws.isBlank(charset) && !charset.equalsIgnoreCase(defCharset)) {
                    table.setCharset(charset);
                }

                String collation = rs.getString("TABLE_COLLATION");
                if (!Ws.isBlank(collation) && !collation.equalsIgnoreCase(defCollation)) {
                    table.setCollation(collation);
                }

                tables.put(name, table);
            }
        }

        // 字段，保持表中顺序
        sql = "SELECT TABLE_NAME, COLUMN_NAME, COLUMN_DEFAULT, IS_NULLABLE, DATA_TYPE,"
              + " COLUMN_TYPE, CHARACTER_SET_NAME, COLLATION_NAME, EXTRA"
              + " FROM information_schema.COLUMNS"
              + " WHERE TABLE_SCHEMA = DATABASE()"
              + " ORDER BY TABLE_NAME, ORDINAL_POSITION";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String tableName = rs.getString("TABLE_NAME");
                WNodeTableSchema table = tables.get(tableName);
                if (null == table) {
                    continue;
                }
                WNodeColumnSchema col = new WNodeColumnSchema();
                col.setName(rs.getString("COLUMN_NAME"));
                col.setType(rs.getString("COLUMN_TYPE"));

                if ("NO".equalsIgnoreCase(rs.getString("IS_NULLABLE"))) {
                    col.setNotNull(Boolean.TRUE);
                }

                String dataType = rs.getString("DATA_TYPE");
                String rawDefault = rs.getString("COLUMN_DEFAULT");
                String defaultValue = normalizeDefault(dataType, rawDefault);
                if (null != defaultValue) {
                    col.setDefaultValue(defaultValue);
                }

                String effectiveCharset = null != table.getCharset()
                        ? table.getCharset()
                        : defCharset;
                String effectiveCollation = null != table.getCollation()
                        ? table.getCollation()
                        : defCollation;
                String colCharset = rs.getString("CHARACTER_SET_NAME");
                if (!Ws.isBlank(colCharset)
                    && !colCharset.equalsIgnoreCase(effectiveCharset)) {
                    col.setCharset(colCharset);
                }
                String colCollation = rs.getString("COLLATION_NAME");
                if (!Ws.isBlank(colCollation)
                    && !colCollation.equalsIgnoreCase(effectiveCollation)) {
                    col.setCollation(colCollation);
                }

                String extra = rs.getString("EXTRA");
                if (!Ws.isBlank(extra)) {
                    col.setExtra(extra);
                }
                table.getColumns().add(col);
            }
        }

        // 索引
        Map<String, Map<String, WNodeIndexSchema>> indexMap = new LinkedHashMap<>();
        sql = "SELECT TABLE_NAME, INDEX_NAME, NON_UNIQUE, SEQ_IN_INDEX, COLUMN_NAME"
              + " FROM information_schema.STATISTICS"
              + " WHERE TABLE_SCHEMA = DATABASE()"
              + " ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String tableName = rs.getString("TABLE_NAME");
                if (!tables.containsKey(tableName)) {
                    continue;
                }
                String indexName = rs.getString("INDEX_NAME");
                Map<String, WNodeIndexSchema> indexes = indexMap.computeIfAbsent(tableName,
                                                                               k -> new LinkedHashMap<>());
                WNodeIndexSchema idx = indexes.get(indexName);
                if (null == idx) {
                    idx = new WNodeIndexSchema();
                    idx.setName(indexName);
                    idx.setUnique(0 == rs.getInt("NON_UNIQUE"));
                    indexes.put(indexName, idx);
                }
                String col = rs.getString("COLUMN_NAME");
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
        sql = "SELECT k.TABLE_NAME, k.CONSTRAINT_NAME, k.COLUMN_NAME,"
              + " k.REFERENCED_TABLE_NAME, k.REFERENCED_COLUMN_NAME,"
              + " r.UPDATE_RULE, r.DELETE_RULE"
              + " FROM information_schema.KEY_COLUMN_USAGE k"
              + " JOIN information_schema.REFERENTIAL_CONSTRAINTS r"
              + "   ON r.CONSTRAINT_SCHEMA = k.CONSTRAINT_SCHEMA"
              + "  AND r.CONSTRAINT_NAME = k.CONSTRAINT_NAME"
              + "  AND r.TABLE_NAME = k.TABLE_NAME"
              + " WHERE k.TABLE_SCHEMA = DATABASE()"
              + "   AND k.REFERENCED_TABLE_NAME IS NOT NULL"
              + " ORDER BY k.TABLE_NAME, k.CONSTRAINT_NAME, k.ORDINAL_POSITION";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String tableName = rs.getString("TABLE_NAME");
                if (!tables.containsKey(tableName)) {
                    continue;
                }
                String fkName = rs.getString("CONSTRAINT_NAME");
                Map<String, WNodeForeignKeySchema> fks = fkMap.computeIfAbsent(tableName,
                                                                              k -> new LinkedHashMap<>());
                WNodeForeignKeySchema fk = fks.get(fkName);
                if (null == fk) {
                    fk = new WNodeForeignKeySchema();
                    fk.setName(fkName);
                    fk.setOnUpdate(rs.getString("UPDATE_RULE"));
                    fk.setOnDelete(rs.getString("DELETE_RULE"));
                    WNodeForeignKeyRef ref = new WNodeForeignKeyRef();
                    ref.setTable(rs.getString("REFERENCED_TABLE_NAME"));
                    fk.setReferences(ref);
                    fks.put(fkName, fk);
                }
                String col = rs.getString("COLUMN_NAME");
                if (null != col) {
                    fk.getColumns().add(col);
                }
                String refCol = rs.getString("REFERENCED_COLUMN_NAME");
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
        List<String> names = new ArrayList<>();
        String sql = "SELECT TABLE_NAME FROM information_schema.VIEWS"
                     + " WHERE TABLE_SCHEMA = DATABASE()"
                     + " ORDER BY TABLE_NAME";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }

        List<WNodeViewSchema> views = new ArrayList<>();
        for (String name : names) {
            String quoted = "`" + name.replace("`", "``") + "`";
            String createSql = null;
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SHOW CREATE VIEW " + quoted)) {
                if (rs.next()) {
                    createSql = rs.getString(2);
                }
            }
            WNodeViewSchema view = new WNodeViewSchema(name, createSql);
            views.add(view);
        }
        return views;
    }

    private static String charsetOfCollation(String collation) {
        if (Ws.isBlank(collation)) {
            return null;
        }
        int pos = collation.indexOf('_');
        return pos > 0 ? collation.substring(0, pos) : collation;
    }

    private static String normalizeDefault(String dataType, String raw) {
        if (null == raw) {
            return null;
        }
        String type = null == dataType ? "" : dataType.toLowerCase();
        boolean stringLike = type.contains("char")
                             || type.contains("text")
                             || type.contains("enum")
                             || type.contains("set")
                             || type.contains("binary")
                             || type.contains("blob");
        boolean temporal = type.contains("date") || type.contains("time");
        if (stringLike) {
            String trimmed = raw.trim();
            if (trimmed.startsWith("'") && trimmed.endsWith("'")) {
                return raw;
            }
            if (trimmed.startsWith("(")) {
                return raw;
            }
            return quoteSql(raw);
        }
        if (temporal) {
            String trimmed = raw.trim();
            if (trimmed.startsWith("'") && trimmed.endsWith("'")) {
                return raw;
            }
            String upper = trimmed.toUpperCase();
            if (upper.startsWith("CURRENT_")
                || upper.startsWith("LOCALTIME")
                || upper.startsWith("LOCALTIMESTAMP")
                || upper.startsWith("NOW(")
                || upper.contains("(")) {
                return raw;
            }
            return quoteSql(raw);
        }
        return raw;
    }

    private static String quoteSql(String raw) {
        String escaped = raw.replace("\\", "\\\\").replace("'", "''");
        return "'" + escaped + "'";
    }

}
