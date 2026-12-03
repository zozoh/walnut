package com.site0.walnut.ext.data.sqlx.ast;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.nutz.lang.util.NutMap;
import com.site0.walnut.ext.data.sqlx.tmpl.SqlParam;
import com.site0.walnut.util.Wlang;

public class SqlCriteriaNodeTest {

    @Test
    public void test_str_info_range() {
        NutMap q = new NutMap();
        NutMap r = new NutMap();
        r.put("hasMinValue", true);
        r.put("minValue", "2025");
        r.put("minValueIncluded", true);
        r.put("hasMaxValue", true);
        r.put("maxValue", "2026");
        r.put("maxValueIncluded", true);
        q.put("ct", r);
        q.put("age", 25);
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);
        assertEquals("(ct>='2025' AND ct<='2026') AND age=25", cri.toSql(false));

    }

    @Test
    public void test_str_map_range() {
        NutMap q = NutMap.WRAP("{ct:{$gte:'2025', $lte:'2026'}}");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);
        assertEquals("(ct>='2025' AND ct<='2026')", cri.toSql(false));

        q = NutMap.WRAP("{ct:{$eq:'2025'}}");
        cri = SqlCriteria.toCriNode(q);
        assertEquals("ct='2025'", cri.toSql(false));
        
        q = NutMap.WRAP("{ct:{$ne:'2025'}}");
        cri = SqlCriteria.toCriNode(q);
        assertEquals("NOT ct='2025'", cri.toSql(false));

        q = NutMap.WRAP("{ct:'Str[20251223]'}");
        cri = SqlCriteria.toCriNode(q);
        assertEquals("ct='20251223'", cri.toSql(false));
    }

    @Test
    public void test_str_date_range() {
        NutMap q = NutMap.WRAP("{ct:'Str[2025,2026]'}");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);
        assertEquals("(ct>='2025' AND ct<='2026')", cri.toSql(false));

        q = NutMap.WRAP("{ct:'Str[20251223]'}");
        cri = SqlCriteria.toCriNode(q);
        assertEquals("ct='20251223'", cri.toSql(false));
        
        q = NutMap.WRAP("{ct:'Str[2025,)'}");
        cri = SqlCriteria.toCriNode(q);
        assertEquals("ct>='2025'", cri.toSql(false));

        q = NutMap.WRAP("{ct:'Str[,2026]'}");
        cri = SqlCriteria.toCriNode(q);
        assertEquals("ct<='2026'", cri.toSql(false));
    }

    @Test
    public void test_and_or_list() {
        NutMap q = NutMap.WRAP("{a:'A',$and:[{x:100},{y:99}]}");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);

        assertEquals("a='A' AND (x=100 OR y=99)", cri.toSql(false));
        assertEquals("a=? AND (x=? OR y=?)", cri.toSql(true));

        cri.setNot(true);
        assertEquals("NOT (a='A' AND (x=100 OR y=99))", cri.toSql(false));
        assertEquals("NOT (a=? AND (x=? OR y=?))", cri.toSql(true));

        List<SqlParam> params = new ArrayList<>(5);
        params.clear();
        cri.joinParams(params);
        assertEquals(3, params.size());
        assertEquals("a=\"A\"", params.get(0).toString());
        assertEquals("x=100", params.get(1).toString());
        assertEquals("y=99", params.get(2).toString());
    }

    @Test
    public void test_true() {
        List<SqlParam> params = new ArrayList<>(5);
        NutMap q = Wlang.map("a: true");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);

        assertEquals("a=1", cri.toSql(false));
        assertEquals("a=?", cri.toSql(true));

        cri.setNot(true);
        assertEquals("NOT a=1", cri.toSql(false));
        assertEquals("NOT a=?", cri.toSql(true));

        params.clear();
        cri.joinParams(params);
        assertEquals(1, params.size());
        assertEquals("a=true", params.get(0).toString());
    }

    @Test
    public void test_or_list() {
        List<SqlParam> params = new ArrayList<>(5);
        NutMap q1 = Wlang.map("'!a':'[100,]'");
        NutMap q2 = Wlang.map("b:20,c:'[45,]'");
        List<Object> q = Wlang.list(q1, q2);
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);

        assertEquals("NOT a>=100 OR (b=20 AND c>=45)", cri.toSql(false));
        assertEquals("NOT a>=? OR (b=? AND c>=?)", cri.toSql(true));

        cri.setNot(true);
        assertEquals("NOT (NOT a>=100 OR (b=20 AND c>=45))", cri.toSql(false));
        assertEquals("NOT (NOT a>=? OR (b=? AND c>=?))", cri.toSql(true));

        params.clear();
        cri.joinParams(params);
        assertEquals(3, params.size());
        assertEquals("a=100", params.get(0).toString());
        assertEquals("b=20", params.get(1).toString());
        assertEquals("c=45", params.get(2).toString());
    }

    @Test
    public void test_not_not() {
        List<SqlParam> params = new ArrayList<>(5);
        NutMap q = Wlang.map("'!a': '[100,]'");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);

        assertEquals("NOT a>=100", cri.toSql(false));
        assertEquals("NOT a>=?", cri.toSql(true));

        cri.setNot(true);
        assertEquals("a>=100", cri.toSql(false));
        assertEquals("a>=?", cri.toSql(true));

        params.clear();
        cri.joinParams(params);
        assertEquals(1, params.size());
        assertEquals("a=100", params.get(0).toString());
    }

    @Test
    public void test_name_not() {
        List<SqlParam> params = new ArrayList<>(5);
        NutMap q = Wlang.map("'!a':'AA',x:{$lt:8},'!y':'(,20]'");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);

        assertEquals("NOT a='AA' AND x<8 AND NOT y<=20", cri.toSql(false));
        assertEquals("NOT a=? AND x<? AND NOT y<=?", cri.toSql(true));

        cri.setNot(true);
        assertEquals("NOT (NOT a='AA' AND x<8 AND NOT y<=20)", cri.toSql(false));
        assertEquals("NOT (NOT a=? AND x<? AND NOT y<=?)", cri.toSql(true));

        params.clear();
        cri.joinParams(params);
        assertEquals(3, params.size());
        assertEquals("a=\"AA\"", params.get(0).toString());
        assertEquals("x=8", params.get(1).toString());
        assertEquals("y=20", params.get(2).toString());
    }

    @Test
    public void test_like_and_enum() {
        List<SqlParam> params = new ArrayList<>(5);
        NutMap q = Wlang.map("a:'*A?B',b:[1,'X','Y']");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);

        assertEquals("a LIKE '%A_B' AND b IN (1,'X','Y')", cri.toSql(false));
        assertEquals("a LIKE ? AND b IN (?,?,?)", cri.toSql(true));

        cri.setNot(true);
        assertEquals("NOT (a LIKE '%A_B' AND b IN (1,'X','Y'))", cri.toSql(false));
        assertEquals("NOT (a LIKE ? AND b IN (?,?,?))", cri.toSql(true));

        params.clear();
        cri.joinParams(params);
        assertEquals(4, params.size());
        assertEquals("a=\"%A_B\"", params.get(0).toString());
        assertEquals("b.0=1", params.get(1).toString());
        assertEquals("b.1=\"X\"", params.get(2).toString());
        assertEquals("b.2=\"Y\"", params.get(3).toString());
    }

    @Test
    public void test_range_and_regexp() {
        List<SqlParam> params = new ArrayList<>(5);
        NutMap q = Wlang.map("a:'[100,300)',b:'^xyz'");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);

        assertEquals("(a>=100 AND a<300) AND b REGEXP '^xyz'", cri.toSql(false));
        assertEquals("(a>=? AND a<?) AND b REGEXP ?", cri.toSql(true));

        cri.setNot(true);
        assertEquals("NOT ((a>=100 AND a<300) AND b REGEXP '^xyz')", cri.toSql(false));
        assertEquals("NOT ((a>=? AND a<?) AND b REGEXP ?)", cri.toSql(true));

        params.clear();
        cri.joinParams(params);
        assertEquals(3, params.size());
        assertEquals("a=100", params.get(0).toString());
        assertEquals("a=300", params.get(1).toString());
        assertEquals("b=\"^xyz\"", params.get(2).toString());
    }

    @Test
    public void test_negative_range() {
        // 单值：精确等于
        NutMap q = Wlang.map("a:'[-2000]'");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);
        assertEquals("a=-2000", cri.toSql(false));
        assertEquals("a=?", cri.toSql(true));

        List<SqlParam> params = new ArrayList<>(5);
        cri.joinParams(params);
        assertEquals(1, params.size());
        assertEquals("a=-2000", params.get(0).toString());

        // 两侧都有值的闭区间
        q = Wlang.map("a:'[-3000,-1000]'");
        cri = SqlCriteria.toCriNode(q);
        assertEquals("(a>=-3000 AND a<=-1000)", cri.toSql(false));
        assertEquals("(a>=? AND a<=?)", cri.toSql(true));

        params.clear();
        cri.joinParams(params);
        assertEquals(2, params.size());
        assertEquals("a=-3000", params.get(0).toString());
        assertEquals("a=-1000", params.get(1).toString());

        // 只有下界
        q = Wlang.map("a:'[-2000,]'");
        assertEquals("a>=-2000", SqlCriteria.toCriNode(q).toSql(false));

        // 只有上界
        q = Wlang.map("a:'[,-2000]'");
        assertEquals("a<=-2000", SqlCriteria.toCriNode(q).toSql(false));

        // 浮点
        q = Wlang.map("a:'[-2000.5]'");
        assertEquals("a=-2000.5", SqlCriteria.toCriNode(q).toSql(false));

        // 长整数（10 位，走 long 分支）
        q = Wlang.map("a:'[-2000000000]'");
        assertEquals("a=-2000000000", SqlCriteria.toCriNode(q).toSql(false));
    }

    @Test
    public void test_negative_range_guards() {
        // 普通负数字符串不是区间
        NutMap q = Wlang.map("a:'-2000'");
        assertEquals("a='-2000'", SqlCriteria.toCriNode(q).toSql(false));

        // Str[] 前缀仍然强制按字符串处理
        q = Wlang.map("a:'Str[-2000]'");
        assertEquals("a='-2000'", SqlCriteria.toCriNode(q).toSql(false));

        // 日期区间不能被符号改造误伤（会先展开为毫秒数）
        q = Wlang.map("a:'[2021-05-13,]'");
        String sql = SqlCriteria.toCriNode(q).toSql(false);
        assertTrue(sql, sql.startsWith("a>="));
        assertTrue(sql, sql.matches("a>=[0-9]{10,}"));
    }

    @Test
    public void test_null_eq() {
        List<SqlParam> params = new ArrayList<>(5);
        NutMap q = Wlang.map("a:'AAA',b:null,c:''");
        SqlCriteriaNode cri = SqlCriteria.toCriNode(q);

        assertEquals("a='AAA' AND b IS NULL AND NOT c IS NULL", cri.toSql(false));
        assertEquals("a=? AND b IS NULL AND NOT c IS NULL", cri.toSql(true));

        cri.setNot(true);
        assertEquals("NOT (a='AAA' AND b IS NULL AND NOT c IS NULL)", cri.toSql(false));
        assertEquals("NOT (a=? AND b IS NULL AND NOT c IS NULL)", cri.toSql(true));

        params.clear();
        cri.joinParams(params);
        assertEquals(1, params.size());
        assertEquals("a=\"AAA\"", params.get(0).toString());
    }

}
