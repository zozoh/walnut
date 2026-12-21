package com.site0.walnut.core;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.nutz.lang.util.NutBean;
import org.nutz.lang.util.NutMap;
import org.nutz.mongo.ZMoCo;
import org.nutz.web.WebConfig;

import com.site0.walnut.api.box.WnBoxService;
import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.io.MimeMap;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnIoIndexer;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.lock.WnLockApi;
import com.site0.walnut.core.bm.bml.LocalSha1BM;
import com.site0.walnut.core.bm.localfile.LocalFileBM;
import com.site0.walnut.core.bm.localfile.LocalFileWBM;
import com.site0.walnut.core.bm.redis.RedisBM;
import com.site0.walnut.core.bm.vofs.VofsBM;
import com.site0.walnut.core.bm.bmv.VXDataSignBM;
import com.site0.walnut.core.indexer.localfile.LocalFileIndexer;
import com.site0.walnut.core.indexer.localfile.LocalFileWIndexer;
import com.site0.walnut.core.indexer.mongo.MongoIndexer;
import com.site0.walnut.ext.sys.redis.Wedis;
import com.site0.walnut.ext.sys.redis.WedisConfig;
import com.site0.walnut.ext.xo.impl.XoService;
import com.site0.walnut.impl.box.JvmExecutorFactory;
import com.site0.walnut.login.WnLoginApi;
import com.site0.walnut.login.usr.WnSimpleUser;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.MongoDB;
import com.site0.walnut.util.Wdisks;
import com.site0.walnut.util.Wfiles;
import com.site0.walnut.util.Wlang;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.WnConfig;
import com.site0.walnut.util.WnWeb;
import com.site0.walnut.util.tmpl.WnTmpl;
import com.site0.walnut.web2.service.WnServiceFactory;

/**
 * JUnit 集成测试的服务入口。
 * <p>
 * 通用服务一律委托 {@link WnServiceFactory} 装配；本类只保留测试隔离、清库和测试专用映射。
 * 工厂按需创建，构造函数只读配置，因此不碰数据库的纯单元测试不会被连接数据库。
 */
public class IoCoreSetup {

    private static final String[] CLEAN_TARGET_KEYS = {
            "mongo-uri", "mongo-host", "mongo-port", "mongo-db", "mongo-usr",
            "redis-host", "redis-port", "redis-ssl",
            "redis-db-refer", "redis-db-bm", "redis-db-handle", "redis-db-lock",
            "global-bm-bucket", "global-bm-swap", "local-file-home"
    };

    private static final String[] REDIS_DB_KEYS = {
            "redis-db-refer", "redis-db-bm", "redis-db-handle", "redis-db-lock"
    };

    private static final int TEST_REDIS_DB = 15;

    /**
     * 测试配置文件解析出的声明值（test.properties + $include，不含环境变量/System property）。
     */
    private final WebConfig declared;

    /**
     * 生效配置：WnConfig 会继续叠加 System properties 和系统环境变量。
     */
    private final WnConfig conf;

    private WnServiceFactory factory;

    private boolean storesReady;

    private boolean servicesReady;

    public IoCoreSetup() {
        this.declared = new WebConfig("test.properties");
        this.conf = new WnConfig("test.properties");
    }

    private synchronized WnServiceFactory ensureFactory() {
        if (null == factory) {
            factory = new WnServiceFactory(conf);
        }
        return factory;
    }

    /**
     * 参照 WnWebBoot.setup()：关键目录 -> initStores -> 绑定服务。不启动 HTTP / 后台线程。
     */
    private synchronized void ensureStores() {
        ensureFactory();
        if (storesReady) {
            return;
        }
        WnIo io = factory.getIo();
        WnWeb.makeWalnutKeyDirIfNoExists(io);
        factory.initStores();
        Wn.bindServices(factory.getServiceHolder());
        storesReady = true;
    }

    /**
     * 按需执行 WnServiceFactory.initServices()（建 /sys/tasks 等目录），并确保测试用户存在。
     */
    public synchronized void initServices() {
        ensureStores();
        if (servicesReady) {
            return;
        }
        WnLoginApi auth = factory.getLoginApi();
        WnUser root = auth.addRootUserIfNoExists("123456");
        auth.addGuestUserIfNoExists();
        Wn.WC().setMe(root);
        factory.initServices();
        servicesReady = true;
    }

    /**
     * 释放当前工厂。只关连接，不删数据。
     */
    public synchronized void close() {
        if (null == factory) {
            return;
        }
        try {
            if (factory.hasBean("boxService")) {
                WnBoxService boxes = factory.getBoxService();
                if (null != boxes) {
                    boxes.shutdown();
                }
            }
        }
        finally {
            try {
                factory.depose();
            }
            finally {
                factory = null;
                storesReady = false;
                servicesReady = false;
            }
        }
    }

    public String getConifg(String key) {
        return conf.get(key);
    }

    public WnUser genAccount(String name) {
        WnUser u = new WnSimpleUser(name);
        u.setMainGroup(name);
        u.setId(Wn.genId());
        return u;
    }

    public WnIo getIo() {
        return ensureFactory().getIo();
    }

    public WnIo getRawIo() {
        return ensureFactory().getRawIo();
    }

    public WnIo getHookedIo() {
        return ensureFactory().getHookedIo();
    }

    public WnLoginApi getLoginApi() {
        ensureStores();
        return factory.getLoginApi();
    }

    public WnBoxService getBoxService() {
        ensureStores();
        return factory.getBoxService();
    }

    public JvmExecutorFactory getJvmExecutorFactory() {
        ensureStores();
        return factory.getJvmExecutorFactory();
    }

    public WnServiceHolder getServiceFactory() {
        ensureStores();
        return factory.getServiceHolder();
    }

    public WnIoMapping getGlobalIoMapping() {
        WnIoIndexer indexer = this.getGlobalIndexer();
        WnIoBM bm = this.getGlobalIoBM();
        return new WnIoMapping(indexer, bm);
    }

    public WnIoMapping getLocalFileMapping() {
        WnIoIndexer indexer = this.getLocalFileIndexer();
        WnIoBM bm = this.getLocalFileBM();
        return new WnIoMapping(indexer, bm);
    }

    public WnIoMapping getGlobalRedisBMMapping() {
        WnIoIndexer indexer = this.getGlobalIndexer();
        WnIoBM bm = this.getRedisBM();
        return new WnIoMapping(indexer, bm);
    }

    public LocalSha1BM getGlobalIoBM() {
        return ensureFactory().getGlobalBM();
    }

    public WnIoHandleManager getWnIoHandleManager() {
        return ensureFactory().getIoHandleManager();
    }

    public WnIoMappingFactory getWnIoMappingFactory() {
        return ensureFactory().getIoMappingFactory();
    }

    public WnReferApi getWnReferApi() {
        return ensureFactory().getReferApi();
    }

    public WnLockApi getRedisLockApi() {
        return ensureFactory().getLockApi();
    }

    /**
     * 供 OTP/Captcha 等测试使用的 Redis 连接配置（与 refer 共用测试库）。
     */
    public WedisConfig getWedisConfig() {
        return ensureFactory().getRedisConfigForIoRefers();
    }

    /**
     * 局部文件映射是测试专用的映射，不在运行时装配列表里；这里仍用工厂的通用部件构造它。
     */
    public LocalFileBM getLocalFileBM() {
        WnIoHandleManager handles = getWnIoHandleManager();
        File dHome = getLocalFileHome();
        if (!dHome.exists()) {
            Wfiles.createDirIfNoExists(dHome);
        }
        return new LocalFileWBM(handles, dHome);
    }

    public VofsBM getVofsBM(XoService api) {
        WnIoHandleManager handles = getWnIoHandleManager();
        String phSwap = Wdisks.normalize(conf.get("global-bm-swap"));
        return new VofsBM(handles, phSwap, api);
    }

    public VXDataSignBM getVxDataSignBM(XoService api) {
        WnIoHandleManager handles = getWnIoHandleManager();
        String phSwap = Wdisks.normalize(conf.get("global-bm-swap"));
        WnReferApi refers = this.getWnReferApi();
        return new VXDataSignBM(handles,
                                phSwap,
                                true,
                                "sha1",
                                "22",
                                api,
                                refers);
    }

    public RedisBM getRedisBM() {
        return ensureFactory().getRedisBM();
    }

    public LocalFileIndexer getLocalFileIndexer() {
        File dHome = getLocalFileHome();
        if (!dHome.exists()) {
            Wfiles.createDirIfNoExists(dHome);
        }
        WnObj oHome = this.getRootNode();
        return new LocalFileWIndexer(oHome, this.getMimes(), dHome);
    }

    public File getLocalFileHome() {
        String ph = conf.get("local-file-home");
        String aph = Wdisks.normalize(ph);
        return new File(aph);
    }

    public MongoIndexer getGlobalIndexer() {
        return ensureFactory().getGlobalIndexer();
    }

    public WnConfig getProperties() {
        return conf;
    }

    public String explainConfig(String text) {
        NutBean ctx = new NutMap();
        ctx.putAll(conf.toMap());
        return WnTmpl.exec(text, ctx);
    }

    public MimeMap getMimes() {
        return ensureFactory().getMimes();
    }

    public WnObj getRootNode() {
        return conf.getRootTreeNode();
    }

    public ZMoCo getMongoCoObj() {
        return ensureFactory().getMongoDB().getCollection("obj");
    }

    public ZMoCo getMongoCoExpi() {
        return ensureFactory().getMongoDB().getCollection("expi");
    }

    // -------------------------------------------------------------
    // 清库：只清 test.properties / test_local.properties 声明的测试目标
    // -------------------------------------------------------------

    /**
     * 校验生效目标（WnConfig 合并环境变量/System property 之后）仍等于测试配置声明的隔离目标。
     * 任何被外部覆盖到别处的目标都在删除前直接失败。
     */
    private void assertCleanTargets() {
        for (String key : CLEAN_TARGET_KEYS) {
            String want = declared.get(key);
            String got = conf.get(key);
            if (!sameTargetValue(key, want, got)) {
                throw new IllegalStateException(String.format(
                        "Refuse to clean test data: effective '%s'='%s' differs from test.properties declaration '%s' (environment/System property overrides of cleanup targets are not allowed)",
                        key,
                        got,
                        want));
            }
        }

        if (!"walnut_unit".equals(conf.get("mongo-db"))) {
            throw new IllegalStateException("Refuse to clean test data: mongo-db must be 'walnut_unit', but is '"
                                            + conf.get("mongo-db")
                                            + "'");
        }

        for (String key : REDIS_DB_KEYS) {
            int db = conf.getInt(key, -1);
            if (db != TEST_REDIS_DB) {
                throw new IllegalStateException("Refuse to clean test data: '"
                                                + key
                                                + "' must be "
                                                + TEST_REDIS_DB
                                                + ", but is "
                                                + db);
            }
        }

        assertTestDir("local-file-home", ".walnut/test/localfile");
        assertTestDir("global-bm-bucket", ".walnut/test/localbm/bucket");
        assertTestDir("global-bm-swap", ".walnut/test/localbm/swap");
    }

    private static boolean sameTargetValue(String key, String want, String got) {
        if (null != want) {
            want = want.trim();
        }
        if (null != got) {
            got = got.trim();
        }
        if (isPathKey(key)) {
            want = normalizeTargetPath(want);
            got = normalizeTargetPath(got);
        }
        return Objects.equals(want, got);
    }

    private static boolean isPathKey(String key) {
        return key.endsWith("-bucket") || key.endsWith("-swap") || "local-file-home".equals(key);
    }

    private static String normalizeTargetPath(String path) {
        if (null == path) {
            return null;
        }
        String aph = Wdisks.normalize(path);
        if (null == aph) {
            return null;
        }
        aph = aph.replace('\\', '/');
        while (aph.length() > 1 && aph.endsWith("/")) {
            aph = aph.substring(0, aph.length() - 1);
        }
        return aph;
    }

    private void assertTestDir(String key, String suffix) {
        String path = normalizeTargetPath(conf.get(key));
        if (null == path || !path.endsWith(suffix)) {
            throw new IllegalStateException("Refuse to clean test data: unsafe path for '"
                                            + key
                                            + "': "
                                            + path);
        }
    }

    /**
     * 清空测试数据并重置工厂。先关闭旧工厂，再用一份新的 stage-1 工厂清库并留给后续测试。
     */
    public synchronized void cleanAllData() {
        assertCleanTargets();
        close();
        Wn.Ctx.clear();
        ensureFactory();
        cleanMongo();
        cleanLocalFileHome();
        cleanLocalIoBM();
        cleanRedisData();
    }

    public void cleanMongo() {
        assertCleanTargets();
        MongoDB mongo = ensureFactory().getMongoDB();
        mongo.getRawApi().drop();
    }

    public void cleanLocalFileHome() {
        assertCleanTargets();
        File d = getLocalFileHome();
        if (d.exists()) {
            String aph = Wfiles.getAbsPath(d).replace('\\', '/');
            if (aph.endsWith(".walnut/test/localfile")) {
                Wfiles.clearDir(d);
            } else {
                throw Wlang.makeThrow("!!!删除这个路径有点危险：%s", aph);
            }
        }
    }

    public void cleanLocalIoBM() {
        assertCleanTargets();
        String phBucket = conf.get("global-bm-bucket");
        String aphBucket = Wdisks.normalize(phBucket);
        File d = new File(aphBucket);
        if (d.exists()) {
            String aph = Wfiles.getAbsPath(d).replace('\\', '/');
            if (aph.endsWith(".walnut/test/localbm/bucket")) {
                Wfiles.clearDir(d);
            } else {
                throw Wlang.makeThrow("!!!删除这个路径有点危险：%s", aph);
            }
        }

        String phSwap = conf.get("global-bm-swap");
        String aphSwap = Wdisks.normalize(phSwap);
        d = new File(aphSwap);
        if (d.exists()) {
            String aph = Wfiles.getAbsPath(d).replace('\\', '/');
            if (aph.endsWith(".walnut/test/localbm/swap")) {
                Wfiles.clearDir(d);
            } else {
                throw Wlang.makeThrow("!!!删除这个路径有点危险：%s", aph);
            }
        }
    }

    public void cleanRedisData() {
        assertCleanTargets();
        WnServiceFactory f = ensureFactory();
        // refer/bm/handle/lock 各用自己的键前缀，共用同一个测试库；去重后只 flush 一次。
        Map<String, WedisConfig> cfgs = new LinkedHashMap<>();
        for (WedisConfig rc : new WedisConfig[]{f.getRedisConfigForIoRefers(),
                                                f.getRedisConfigForIoBM(),
                                                f.getRedisConfigForIoHandle(),
                                                f.getRedisConfigForLockApi()}) {
            cfgs.put(rc.getLink() + "/" + rc.getDatabase(), rc);
        }
        for (WedisConfig rc : cfgs.values()) {
            Wedis.run(rc, jed -> {
                jed.flushDB();
            });
        }
    }

}
