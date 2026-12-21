package com.site0.walnut.core;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * 清库保护：WnConfig 会合并 System properties / 环境变量，任何把清理目标改到测试隔离区外的
 * 覆盖，都必须在删除前失败。
 */
public class IoCoreSetupCleanGuardTest {

    private String oldMongoDb;

    private String oldRedisBm;

    private String oldBucket;

    @Before
    public void saveProperties() {
        oldMongoDb = System.getProperty("mongo-db");
        oldRedisBm = System.getProperty("redis-db-bm");
        oldBucket = System.getProperty("global-bm-bucket");
    }

    @After
    public void restoreProperties() {
        restoreProperty("mongo-db", oldMongoDb);
        restoreProperty("redis-db-bm", oldRedisBm);
        restoreProperty("global-bm-bucket", oldBucket);
    }

    private static void restoreProperty(String key, String value) {
        if (null == value) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    private static void assertRejected(String key, String value) {
        String old = System.getProperty(key);
        try {
            System.setProperty(key, value);
            IoCoreSetup cleanup = new IoCoreSetup();
            try {
                cleanup.cleanAllData();
                fail("cleanAllData should reject overridden " + key);
            }
            catch (IllegalStateException e) {
                assertTrue(e.getMessage(), e.getMessage().contains(key));
            }
        }
        finally {
            restoreProperty(key, old);
        }
    }

    @Test
    public void reject_mongo_database_override() {
        assertRejected("mongo-db", "walnut_unit_guard_probe");
    }

    @Test
    public void reject_redis_database_override() {
        assertRejected("redis-db-bm", "14");
    }

    @Test
    public void reject_bucket_path_override() {
        assertRejected("global-bm-bucket", "~/.walnut/guard-probe/bucket");
    }

}
