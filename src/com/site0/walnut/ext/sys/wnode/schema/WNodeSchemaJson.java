package com.site0.walnut.ext.sys.wnode.schema;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.nutz.json.Json;
import org.nutz.json.JsonFormat;

import com.site0.walnut.util.Ws;
import com.site0.walnut.util.Wsum;

/**
 * 标准 schema 描述对象的规范 JSON 与摘要。
 *
 * <p>
 * 规范 JSON：UTF-8 无 BOM；对象键按 UTF-8 字节序；数组按契约规定排序；无多余空白、
 * 注释或末尾换行。可选字段为空时省略：{@code notNull=false}、{@code default=null}、
 * {@code charset/collation/extra} 为空、表默认值与数据库默认值相同。
 * </p>
 *
 * <p>
 * 约定：空数组照常输出（{@code indexes/foreignKeys/views/tables} 没有时为空数组）；
 * 索引的 {@code unique:false} 和 {@code columns} 照常输出；外键的
 * {@code onDelete/onUpdate} 总是输出。
 * </p>
 *
 */
public final class WNodeSchemaJson {

    /**
     * @param definition
     *            标准 schema 描述对象
     * @return 规范 JSON 文本（不含末尾换行）
     */
    public static String canonicalJson(WNodeSchemaDefinition definition) {
        Map<String, Object> root = new TreeMap<>();

        putIfText(root, "defaultCharset", definition.getDefaultCharset());
        putIfText(root, "defaultCollation", definition.getDefaultCollation());
        putIfText(root, "defaultEngine", definition.getDefaultEngine());

        List<WNodeTableSchema> tables = new ArrayList<>(definition.getTables());
        tables.sort(Comparator.comparing(WNodeTableSchema::getName,
                                         Comparator.nullsLast(String::compareTo)));
        List<Object> tableList = new ArrayList<>();
        for (WNodeTableSchema table : tables) {
            tableList.add(tableToMap(definition, table));
        }
        root.put("tables", tableList);

        List<WNodeViewSchema> views = new ArrayList<>(definition.getViews());
        views.sort(Comparator.comparing(WNodeViewSchema::getName,
                                        Comparator.nullsLast(String::compareTo)));
        List<Object> viewList = new ArrayList<>();
        for (WNodeViewSchema view : views) {
            Map<String, Object> vm = new TreeMap<>();
            vm.put("name", view.getName());
            vm.put("createSql", view.getCreateSql());
            viewList.add(vm);
        }
        root.put("views", viewList);

        StringBuilder sb = new StringBuilder();
        __writeJson(sb, root);
        return sb.toString();
    }

    /**
     * @param definition
     *            标准 schema 描述对象
     * @return 规范 JSON 的 UTF-8 字节
     */
    public static byte[] canonicalBytes(WNodeSchemaDefinition definition) {
        return canonicalJson(definition).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * @param definition
     *            标准 schema 描述对象
     * @return 规范 JSON 字节的 SHA1（小写十六进制）
     */
    public static String sha1(WNodeSchemaDefinition definition) {
        return sha1(canonicalBytes(definition));
    }

    /**
     * @param bytes
     *            文件内容字节
     * @return SHA1（小写十六进制）
     */
    public static String sha1(byte[] bytes) {
        return Wsum.sha1AsString(bytes);
    }

    private static Map<String, Object> tableToMap(WNodeSchemaDefinition def,
                                                   WNodeTableSchema table) {
        Map<String, Object> tm = new TreeMap<>();
        tm.put("name", table.getName());

        if (!Ws.isBlank(table.getEngine()) && !table.getEngine().equals(def.getDefaultEngine())) {
            tm.put("engine", table.getEngine());
        }
        String tableCharset = firstText(table.getCharset(), def.getDefaultCharset());
        if (!Ws.isBlank(table.getCharset()) && !table.getCharset().equals(def.getDefaultCharset())) {
            tm.put("charset", table.getCharset());
        }
        if (!Ws.isBlank(table.getCollation())
            && !table.getCollation().equals(def.getDefaultCollation())) {
            tm.put("collation", table.getCollation());
        }

        String tableCollation = firstText(table.getCollation(), def.getDefaultCollation());
        List<Object> columns = new ArrayList<>();
        if (null != table.getColumns()) {
            for (WNodeColumnSchema col : table.getColumns()) {
                columns.add(columnToMap(def, tableCharset, tableCollation, col));
            }
        }
        tm.put("columns", columns);

        List<WNodeIndexSchema> indexes = new ArrayList<>();
        if (null != table.getIndexes()) {
            indexes.addAll(table.getIndexes());
        }
        indexes.sort(Comparator.comparing(WNodeIndexSchema::getName,
                                          Comparator.nullsLast(String::compareTo)));
        List<Object> indexList = new ArrayList<>();
        for (WNodeIndexSchema idx : indexes) {
            Map<String, Object> im = new TreeMap<>();
            im.put("name", idx.getName());
            im.put("unique", idx.isUnique());
            im.put("columns", idx.getColumns());
            indexList.add(im);
        }
        tm.put("indexes", indexList);

        List<WNodeForeignKeySchema> fks = new ArrayList<>();
        if (null != table.getForeignKeys()) {
            fks.addAll(table.getForeignKeys());
        }
        fks.sort(Comparator.comparing(WNodeForeignKeySchema::getName,
                                      Comparator.nullsLast(String::compareTo)));
        List<Object> fkList = new ArrayList<>();
        for (WNodeForeignKeySchema fk : fks) {
            Map<String, Object> fm = new TreeMap<>();
            fm.put("name", fk.getName());
            fm.put("columns", fk.getColumns());
            if (null != fk.getReferences()) {
                Map<String, Object> rm = new TreeMap<>();
                rm.put("table", fk.getReferences().getTable());
                rm.put("columns", fk.getReferences().getColumns());
                fm.put("references", rm);
            }
            fm.put("onDelete", fk.getOnDelete());
            fm.put("onUpdate", fk.getOnUpdate());
            fkList.add(fm);
        }
        tm.put("foreignKeys", fkList);

        return tm;
    }

    private static Map<String, Object> columnToMap(WNodeSchemaDefinition def,
                                                   String tableCharset,
                                                   String tableCollation,
                                                   WNodeColumnSchema col) {
        Map<String, Object> cm = new TreeMap<>();
        cm.put("name", col.getName());
        cm.put("type", col.getType());
        if (Boolean.TRUE.equals(col.getNotNull())) {
            cm.put("notNull", true);
        }
        if (null != col.getDefaultValue()) {
            cm.put("default", col.getDefaultValue());
        }
        if (!Ws.isBlank(col.getCharset())
            && !col.getCharset().equals(tableCharset)) {
            cm.put("charset", col.getCharset());
        }
        if (!Ws.isBlank(col.getCollation())
            && !col.getCollation().equals(tableCollation)) {
            cm.put("collation", col.getCollation());
        }
        if (!Ws.isBlank(col.getExtra())) {
            cm.put("extra", col.getExtra());
        }
        return cm;
    }

    private static void putIfText(Map<String, Object> map, String key, String val) {
        if (!Ws.isBlank(val)) {
            map.put(key, val);
        }
    }

    private static String firstText(String a, String b) {
        return !Ws.isBlank(a) ? a : b;
    }

    private static void __writeJson(StringBuilder sb, Object val) {
        if (null == val) {
            sb.append("null");
            return;
        }
        if (val instanceof Map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> en : ((Map<?, ?>) val).entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(Json.toJson(String.valueOf(en.getKey()), JsonFormat.compact()));
                sb.append(':');
                __writeJson(sb, en.getValue());
            }
            sb.append('}');
            return;
        }
        if (val instanceof List) {
            sb.append('[');
            boolean first = true;
            for (Object item : (List<?>) val) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                __writeJson(sb, item);
            }
            sb.append(']');
            return;
        }
        if (val instanceof Number || val instanceof Boolean) {
            sb.append(val);
            return;
        }
        String json = Json.toJson(val, JsonFormat.compact());
        sb.append(null == json ? "null" : json);
    }

    private WNodeSchemaJson() {}

}
