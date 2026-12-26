package com.site0.walnut.ext.sys.wnode.schema;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * JDBC URL → schema 查询实现 / type / database 的选择规则。
 */
public class WNodeSchemaProvidersTest {

    @Test
    public void test_mysql_url() {
        assertEquals("mysql",
                     WNodeSchemaProviders.typeOf("jdbc:mysql://127.0.0.1:3306/demo?useSSL=false"));
        assertEquals("demo",
                     WNodeSchemaProviders.databaseOf("jdbc:mysql://127.0.0.1:3306/demo?useSSL=false"));
        WNodeSchemaProvider p = WNodeSchemaProviders.of("jdbc:mysql://127.0.0.1:3306/demo");
        assertTrue(p instanceof WNodeMysqlSchemaProvider);
    }

    @Test
    public void test_postgresql_url() {
        String url = "jdbc:postgresql://127.0.0.1:5432/demo?currentSchema=public";
        assertEquals("postgresql", WNodeSchemaProviders.typeOf(url));
        assertEquals("demo", WNodeSchemaProviders.databaseOf(url));
        WNodeSchemaProvider p = WNodeSchemaProviders.of(url);
        assertTrue(p instanceof WNodePgsqlSchemaProvider);
    }

    @Test
    public void test_mysql_is_default() {
        WNodeSchemaProvider p = WNodeSchemaProviders.of("jdbc:something://host/demo");
        assertTrue(p instanceof WNodeMysqlSchemaProvider);
    }

    @Test
    public void test_provider_type_and_support() {
        WNodeSchemaProvider mysql = new WNodeMysqlSchemaProvider();
        assertEquals("mysql", mysql.getType());
        assertTrue(mysql.supports("jdbc:mysql://127.0.0.1:3306/demo"));

        WNodeSchemaProvider pg = new WNodePgsqlSchemaProvider();
        assertEquals("postgresql", pg.getType());
        assertTrue(pg.supports("jdbc:postgresql://127.0.0.1:5432/demo"));
    }

}
