package com.site0.walnut.ext.sys.wnode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.nutz.json.Json;
import org.nutz.json.JsonFormat;
import org.nutz.lang.util.NutMap;
import org.nutz.web.WebException;

import com.site0.walnut.BaseBoxTest;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.io.WnRace;
import com.site0.walnut.api.lock.WnLock;
import com.site0.walnut.api.lock.WnLockApi;
import com.site0.walnut.ext.sys.wnode.bean.WNodeDaoInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeInitInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaDaoInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaDomainInfo;
import com.site0.walnut.ext.sys.wnode.bean.WNodeSchemaInfo;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.login.usr.WnSimpleUser;
import com.site0.walnut.login.usr.WnUser;
import com.site0.walnut.util.WnConfig;
import com.site0.walnut.util.Wlang;
import com.site0.walnut.util.Wn;

/**
 * WNodeService 的行为验收测试：域信息、schema 缓存、check-domain、init（锁、touch）。
 *
 * <p>
 * 这些测试依赖 Walnut 测试环境（Mongo/Redis）；schema 自动生成路径共用 test.properties 里的
 * MySQL 测试库（方言查询另有测试）。
 * </p>
 */
public class WNodeServiceBehaviorTest extends BaseBoxTest {

    private WNodeService service;

    private WnSession rootSe;

    @Override
    protected void on_before() {
        super.on_before();
        rootSe = auth.createSession(root, Wn.SET_UNIT_TEST);
        this.useSe(rootSe);
        service = new WNodeService(setup.getServiceFactory());
    }

    @Override
    protected void on_after() {
        try {
            if (null != rootSe) {
                auth.removeSession(rootSe);
            }
        }
        finally {
            super.on_after();
        }
    }

    private void useSe(WnSession se) {
        Wn.WC().setSession(se);
        bc.session = se;
        box.setup(bc);
    }

    private WnUser addDomain(String name) {
        WnSimpleUser u = new WnSimpleUser(name);
        u.setEmail(name + "@demo.local");
        u.genSaltAndRawPasswd("123456");
        return auth.addUser(u);
    }

    private WnObj write(String aph, String text) {
        io.createIfExists(null, aph, WnRace.FILE);
        WnObj o = io.check(null, aph);
        io.writeText(o, text);
        return io.check(null, aph);
    }

    private String sha1Hex(byte[] bytes) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        byte[] digest = md.digest(bytes);
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static final String VERSION_JSON = "{"
                                               + "\"version\":\"1.1.17\","
                                               + "\"layout-fingerprint\":\"fp-demo-001\""
                                               + "}";

    private static final String SCHEMA_JSON = "{"
                                              + "\"defaultCharset\":\"utf8mb4\","
                                              + "\"defaultCollation\":\"utf8mb4_general_ci\","
                                              + "\"defaultEngine\":\"InnoDB\","
                                              + "\"tables\":[{"
                                              + "\"columns\":[{\"name\":\"id\",\"type\":\"INT\"}],"
                                              + "\"foreignKeys\":[],"
                                              + "\"indexes\":[],"
                                              + "\"name\":\"t\""
                                              + "}],"
                                              + "\"views\":[]"
                                              + "}";

    private static final String DAO_JSON = "{"
                                           + "\"url\":\"jdbc:mysql://127.0.0.1:3306/demo\","
                                           + "\"username\":\"demo\","
                                           + "\"password\":\"secret\","
                                           + "\"history\":\"~/.domain/hislog.json\""
                                           + "}";

    private void prepareDomainWithSchemaCache(String domain) {
        addDomain(domain);
        write("/home/" + domain + "/.domain/domain.version.json", VERSION_JSON);
        write("/home/" + domain + "/.dao/default.dao.json", DAO_JSON);
        write("/home/" + domain + "/.dao/schema-cache/default.schema.json", SCHEMA_JSON);
    }

    // ----------------------------------------------------------------
    // info
    // ----------------------------------------------------------------

    @Test
    public void test_info_reads_domain_summary() throws Exception {
        String domain = "demo";
        prepareDomainWithSchemaCache(domain);
        String cachePath = "/home/" + domain + "/.dao/schema-cache/default.schema.json";
        byte[] cacheBytes = io.readBytes(io.check(null, cachePath));
        WnObj oVersion = io.check(null, "/home/" + domain + "/.domain/domain.version.json");
        WnObj oCache = io.check(null, cachePath);

        WNodeInfo info = service.info(domain, false, false);

        assertEquals("WN-NODE-INFO/1", info.getProtocol());
        assertTrue(info.getServerTime().matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}$"));
        assertEquals("demo", info.getName());
        assertEquals("1.1.17", info.getVersion());
        assertEquals("fp-demo-001", info.getLayoutFingerprint());
        assertEquals(WNodeTime.utc(oVersion.lastModified()), info.getInitAt());
        assertNotNull(info.getWalnut());

        // owner 用 WnUser.toBean(WnRoleLoader)
        assertEquals("demo", info.getOwner().getString("nm"));
        assertEquals("demo@demo.local", info.getOwner().getString("email"));
        assertTrue(info.getOwner().containsKey("roles"));
        assertTrue(info.getOwner().containsKey("mainRole"));

        List<WNodeDaoInfo> daos = info.getDaos();
        assertEquals(1, daos.size());
        WNodeDaoInfo dao = daos.get(0);
        assertEquals("default", dao.getName());
        assertEquals("mysql", dao.getType());
        assertEquals("demo", dao.getDatabase());
        assertEquals("~/.domain/hislog.json", dao.getHistory());
        assertEquals(sha1Hex(cacheBytes), dao.getSchema());
        assertEquals(1, dao.getTables());
        assertEquals(0, dao.getViews());
        assertEquals(WNodeTime.utc(oCache.lastModified()), dao.getGlanceAt());
        assertNull(info.getCheckDomain());
    }

    @Test
    public void test_info_domain_not_found() {
        try {
            service.info("nodomain", false, false);
            fail("should throw e.wnode.info.domain_not_found");
        }
        catch (WebException e) {
            assertTrue(e.toString(), e.isKey("e.wnode.info.domain_not_found"));
        }
    }

    private String testDaoJson(String history) {
        WnConfig conf = new WnConfig("test.properties");
        NutMap bean = new NutMap();
        bean.put("url", conf.get("jdbc-url"));
        bean.put("username", conf.get("jdbc-username"));
        bean.put("password", conf.get("jdbc-password"));
        if (null != history) {
            bean.put("history", history);
        }
        return Json.toJson(bean, JsonFormat.compact());
    }

    @Test
    public void test_info_generates_missing_schema_cache_with_expiry() throws Exception {
        String domain = "demo";
        addDomain(domain);
        write("/home/" + domain + "/.dao/default.dao.json",
              testDaoJson("~/.domain/hislog.json"));
        String cachePath = "/home/" + domain + "/.dao/schema-cache/default.schema.json";

        long before = Wn.now();
        WNodeInfo info = service.info(domain, false, false);
        long after = Wn.now();

        assertEquals(1, info.getDaos().size());
        WNodeDaoInfo dao = info.getDaos().get(0);
        assertEquals("default", dao.getName());
        assertEquals("mysql", dao.getType());
        assertNotNull("missing schema cache should be generated", dao.getSchema());
        assertNotNull(dao.getGlanceAt());

        WnObj oCache = io.check(null, cachePath);
        assertEquals(sha1Hex(io.readBytes(oCache)), dao.getSchema());
        assertEquals(WNodeTime.utc(oCache.lastModified()), dao.getGlanceAt());
        long expi = oCache.expireTime();
        assertTrue("generated cache must carry expi", expi > 0);
        assertTrue("cache expiry should be at least now + 2h",
                   expi >= before + WNodeSchemaService.CACHE_TTL_MS);
        assertTrue("cache expiry should not exceed now + 2h",
                   expi <= after + WNodeSchemaService.CACHE_TTL_MS);
    }

    @Test
    public void test_info_reuses_valid_schema_cache_without_database() throws Exception {
        String domain = "demo";
        addDomain(domain);
        write("/home/" + domain + "/.dao/default.dao.json",
              testDaoJson("~/.domain/hislog.json"));

        WNodeInfo first = service.info(domain, false, false);
        String cachePath = "/home/" + domain + "/.dao/schema-cache/default.schema.json";
        byte[] cacheBytes = io.readBytes(io.check(null, cachePath));
        long cacheLm = io.check(null, cachePath).lastModified();

        // 缓存有效时不连库：把 DAO 改成连不上的地址，仍应得到旧摘要
        write("/home/" + domain + "/.dao/default.dao.json",
              "{"
              + "\"url\":\"jdbc:mysql://127.0.0.1:1/nope?connectTimeout=1000&socketTimeout=1000\","
              + "\"username\":\"demo\","
              + "\"password\":\"secret\""
              + "}");
        WNodeInfo second = service.info(domain, false, false);

        assertEquals(1, second.getDaos().size());
        assertEquals(first.getDaos().get(0).getSchema(), second.getDaos().get(0).getSchema());
        assertTrue(Arrays.equals(cacheBytes, io.readBytes(io.check(null, cachePath))));
        assertEquals(cacheLm, io.check(null, cachePath).lastModified());
    }

    @Test
    public void test_info_regenerates_expired_schema_cache() throws Exception {
        String domain = "demo";
        addDomain(domain);
        write("/home/" + domain + "/.dao/default.dao.json", testDaoJson(null));
        String cachePath = "/home/" + domain + "/.dao/schema-cache/default.schema.json";

        WNodeInfo first = service.info(domain, false, false);
        WnObj oldCache = io.check(null, cachePath);
        long oldLm = oldCache.lastModified();
        Wlang.sleep(20);
        io.setBy(oldCache.id(), "expi", Wn.now() - 1000L, true);

        WNodeInfo second = service.info(domain, false, false);
        WnObj newCache = io.check(null, cachePath);
        assertTrue("expired cache should be regenerated", newCache.lastModified() > oldLm);
        assertTrue(newCache.expireTime() > Wn.now());
        assertEquals(first.getDaos().get(0).getSchema(), second.getDaos().get(0).getSchema());
    }

    // ----------------------------------------------------------------
    // check-domain
    // ----------------------------------------------------------------

    private void writeCheckScript(String domain, String js) {
        write("/home/" + domain + "/jsbin/check-domain.js", js);
    }

    private static String checkScript(String probe) {
        return "sys.out.println(JSON.stringify({"
               + "ok: true,"
               + " data: {probe: '"
               + probe
               + "', account: sys.getAccountName()}"
               + "}));";
    }

    @Test
    public void test_check_domain_runs_as_owner_and_uses_cache() {
        String domain = "demo";
        addDomain(domain);
        write("/home/" + domain + "/.domain/domain.version.json", VERSION_JSON);
        writeCheckScript(domain, checkScript("one"));

        WNodeInfo info = service.info(domain, false, false);
        assertNotNull(info.getCheckDomain());
        assertTrue(info.getCheckDomain().isOk());
        Object data = info.getCheckDomain().getData();
        assertTrue("data should be an object", data instanceof Map);
        assertEquals("one", ((Map<?, ?>) data).get("probe"));
        // 以域主身份跑
        assertEquals("demo", ((Map<?, ?>) data).get("account"));

        WnObj oCache = io.check(null, "/home/" + domain + "/.domain/check-domain.result.json");
        assertNotNull("check-domain result cache should be written", oCache);
        NutMap cached = Wlang.map(io.readText(oCache));
        assertTrue(cached.getBoolean("ok"));

        // 缓存有效期内，脚本内容变了也应调用缓存
        writeCheckScript(domain, checkScript("two"));
        WNodeInfo info2 = service.info(domain, false, false);
        assertEquals("one", ((Map<?, ?>) info2.getCheckDomain().getData()).get("probe"));

        // force-check 重跑
        WNodeInfo info3 = service.info(domain, false, true);
        assertEquals("two", ((Map<?, ?>) info3.getCheckDomain().getData()).get("probe"));
    }

    @Test
    public void test_check_domain_invalid_output_is_null() {
        String domain = "demo";
        addDomain(domain);
        write("/home/" + domain + "/.domain/domain.version.json", VERSION_JSON);
        writeCheckScript(domain, "sys.out.println('not-json');");

        WNodeInfo info = service.info(domain, false, false);
        assertNull(info.getCheckDomain());
    }

    // ----------------------------------------------------------------
    // schema（只读缓存）
    // ----------------------------------------------------------------

    @Test
    public void test_schema_reads_cached_definition() throws Exception {
        String domain = "demo";
        prepareDomainWithSchemaCache(domain);
        String cachePath = "/home/" + domain + "/.dao/schema-cache/default.schema.json";
        byte[] cacheBytes = io.readBytes(io.check(null, cachePath));
        WnObj oCache = io.check(null, cachePath);

        WNodeSchemaInfo data = service.schema(Collections.singletonList(domain), false);

        assertEquals("WN-NODE-SCHEMA/1", data.getProtocol());
        assertTrue(data.getServerTime().matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}$"));
        assertEquals(1, data.getDomains().size());
        WNodeSchemaDomainInfo dmn = data.getDomains().get(0);
        assertEquals(domain, dmn.getName());
        assertEquals(1, dmn.getDaos().size());

        WNodeSchemaDaoInfo dao = dmn.getDaos().get(0);
        assertTrue(dao.isOk());
        assertEquals("default", dao.getName());
        assertEquals("mysql", dao.getType());
        assertEquals("demo", dao.getDatabase());
        assertEquals("~/.domain/hislog.json", dao.getHistory());
        assertEquals(sha1Hex(cacheBytes), dao.getSchema());
        assertEquals(Integer.valueOf(1), dao.getTables());
        assertEquals(Integer.valueOf(0), dao.getViews());
        assertEquals(WNodeTime.utc(oCache.lastModified()), dao.getGlanceAt());
        assertNotNull(dao.getDefinition());
        assertEquals("utf8mb4", dao.getDefinition().getDefaultCharset());
        assertEquals("InnoDB", dao.getDefinition().getDefaultEngine());
        assertEquals(1, dao.getDefinition().getTables().size());
        assertEquals("t", dao.getDefinition().getTables().get(0).getName());
    }

    @Test
    public void test_schema_read_without_cache_lists_no_daos() {
        String domain = "demo";
        addDomain(domain);
        write("/home/" + domain + "/.dao/default.dao.json", DAO_JSON);

        WNodeSchemaInfo data = service.schema(Collections.singletonList(domain), false);
        assertEquals(1, data.getDomains().size());
        WNodeSchemaDomainInfo dmn = data.getDomains().get(0);
        assertEquals(domain, dmn.getName());
        assertTrue(dmn.getDaos().isEmpty());
    }

    @Test
    public void test_schema_refresh_failure_keeps_old_cache() throws Exception {
        String domain = "demo";
        addDomain(domain);
        write("/home/"
              + domain
              + "/.dao/default.dao.json",
              "{"
                                          + "\"url\":\"jdbc:mysql://127.0.0.1:1/nope?connectTimeout=1000&socketTimeout=1000\","
                                          + "\"username\":\"demo\","
                                          + "\"password\":\"secret\""
                                          + "}");
        String cachePath = "/home/" + domain + "/.dao/schema-cache/default.schema.json";
        write(cachePath, SCHEMA_JSON);
        byte[] before = io.readBytes(io.check(null, cachePath));

        WNodeSchemaInfo data = service.schema(Collections.singletonList(domain), true);
        WNodeSchemaDomainInfo dmn = data.getDomains().get(0);
        assertEquals(1, dmn.getDaos().size());
        WNodeSchemaDaoInfo dao = dmn.getDaos().get(0);
        assertTrue(!dao.isOk());
        assertEquals("default", dao.getName());
        assertEquals("e.wnode.schema.dao_failed", dao.getErrCode());
        assertNotNull(dao.getMsg());
        assertNull(dao.getDefinition());

        byte[] after = io.readBytes(io.check(null, cachePath));
        assertTrue(Arrays.equals(before, after));
    }

    // ----------------------------------------------------------------
    // init
    // ----------------------------------------------------------------

    private void writeInitTemplate(String domain) {
        write("/home/"
              + domain
              + "/.domain/init/"
              + domain
              + ".init",
              "@DIR .domain/\n"
                         + "@FILE .domain/domain.version.json\n"
                         + "%COPY:\n"
                         + "{\"version\":\"1.1.17\",\"layout-fingerprint\":\"fp-init-001\"}\n"
                         + "%END%\n");
    }

    @Test
    public void test_init_returns_domain_version_and_touch_lm() {
        String domain = "demo";
        addDomain(domain);
        writeInitTemplate(domain);

        List<WNodeInitInfo> list = service.init(domain);
        assertEquals(1, list.size());
        WNodeInitInfo info = list.get(0);
        assertEquals(domain, info.getName());
        assertEquals("1.1.17", info.getVersion());
        assertEquals("fp-init-001", info.getLayoutFingerprint());

        String versionPath = "/home/" + domain + "/.domain/domain.version.json";
        WnObj oVer = io.check(null, versionPath);
        assertNotNull(oVer);
        assertEquals(WNodeTime.utc(oVer.lastModified()), info.getInitAt());

        long firstLm = oVer.lastModified();
        Wlang.sleep(20);
        List<WNodeInitInfo> list2 = service.init(domain);
        WnObj oVer2 = io.check(null, versionPath);
        assertTrue("init should touch domain.version.json so lm advances",
                   oVer2.lastModified() > firstLm);
        assertEquals(WNodeTime.utc(oVer2.lastModified()), list2.get(0).getInitAt());
    }

    @Test
    public void test_init_uses_domain_lock() throws Exception {
        String domain = "demo";
        addDomain(domain);
        writeInitTemplate(domain);

        WnLockApi lockApi = setup.getServiceFactory().getLockApi();
        WnLock lock = null;
        try {
            lock = lockApi.tryLock(WNodeInitService.lockName(domain),
                                   "unit-test",
                                   "hold domain init lock",
                                   30000);
            assertNotNull(lock);
            service.init(domain);
            fail("should not init while the domain lock is held");
        }
        catch (WebException e) {
            assertTrue(e.toString(), e.isKey("e.wnode.init.locked"));
        }
        finally {
            if (null != lock) {
                lockApi.freeLock(lock);
            }
        }
    }

}
