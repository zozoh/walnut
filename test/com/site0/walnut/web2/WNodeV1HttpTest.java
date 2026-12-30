package com.site0.walnut.web2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.nutz.json.Json;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.mvc.MockWnMvcRequest;
import com.site0.walnut.mvc.MockWnMvcResponse;
import com.site0.walnut.mvc.WnMvcContext;
import com.site0.walnut.mvc.WnMvcDispatcher;
import com.site0.walnut.mvc.WnMvcFactory;
import com.site0.walnut.mvc.WnMvcFilter;
import com.site0.walnut.mvc.WnMvcMapping;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.WnConfig;
import com.site0.walnut.web2.router.WnRoutes;

/**
 * wnode 1.2 本机 HTTP 接口的控制器测试：路由、配置、来源、令牌与参数校验。
 */
public class WNodeV1HttpTest {

    private WnConfig conf;

    private WnServiceHolder holder;

    private WnMvcFactory factory;

    private WnMvcDispatcher dispatcher;

    private Path tokenFile;

    private final List<Path> tempFiles = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        Wn.Ctx.clear();
        conf = new WnConfig("conf/web.properties");
        tokenFile = newTokenFile("secret-token");
        conf.set("wnode-enabled", "true");
        conf.set("wnode-token-file", tokenFile.toString());
        conf.set("wnode-allow-ips", "127.0.0.1,localhost,::1");

        holder = new WnServiceHolder();
        holder.setConfig(conf);
        factory = new WnMvcFactory().services(holder);
        WnMvcMapping mapping = new WnMvcMapping();
        WnRoutes.register(mapping);
        dispatcher = new WnMvcDispatcher(mapping,
                                         factory,
                                         new WnMvcFilter[0],
                                         new WnMvcFilter[0]);
    }

    @After
    public void tearDown() throws Exception {
        Wn.Ctx.clear();
        for (Path path : tempFiles) {
            Files.deleteIfExists(path);
        }
        tempFiles.clear();
    }

    private Path newTokenFile(String text) throws IOException {
        Path dir = Paths.get("target");
        Files.createDirectories(dir);
        Path path = Files.createTempFile(dir, "wnode-test-token-", ".txt");
        tempFiles.add(path);
        try {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
        }
        catch (UnsupportedOperationException ignored) {
            // Windows 没有 POSIX 权限
        }
        Files.write(path, text.getBytes(StandardCharsets.UTF_8));
        return path;
    }

    private MockWnMvcResponse dispatch(String path, String query, String auth, String peer) {
        MockWnMvcRequest.Builder b = MockWnMvcRequest.builder()
                                                    .method("GET")
                                                    .path(path)
                                                    .remoteAddr(peer)
                                                    .remoteHost(peer);
        if (null != query) {
            b.query(query);
        }
        if (null != auth) {
            b.header("Authorization", auth);
        }
        return dispatch(b.build());
    }

    private MockWnMvcResponse dispatch(MockWnMvcRequest req) {
        MockWnMvcResponse resp = new MockWnMvcResponse();
        WnMvcContext ctx = factory.newContext(req, resp);
        dispatcher.dispatch(ctx);
        return resp;
    }

    private NutMap body(MockWnMvcResponse resp) {
        return Json.fromJson(NutMap.class, resp.bodyString());
    }

    private void assertFailure(MockWnMvcResponse resp, String errCode) {
        NutMap re = body(resp);
        assertEquals(resp.bodyString(), Boolean.FALSE, re.getBoolean("ok"));
        assertEquals(resp.bodyString(), errCode, re.getString("errCode"));
    }

    @Test
    public void test_ping_checks_bearer_token_and_returns_ajax() {
        String path = "/wnode/v1/ping";

        assertFailure(dispatch(path, null, null, "127.0.0.1"),
                      "e.wnode.auth.missing_token");
        assertFailure(dispatch(path, null, "Bearer nope", "127.0.0.1"),
                      "e.wnode.auth.invalid_token");
        assertFailure(dispatch(path, null, "Basic secret-token", "127.0.0.1"),
                      "e.wnode.auth.missing_token");

        MockWnMvcResponse ok = dispatch(path, null, "Bearer secret-token", "127.0.0.1");
        assertEquals(200, ok.status());
        NutMap re = body(ok);
        assertTrue(ok.bodyString(), re.getBoolean("ok"));
        NutMap data = re.getAs("data", NutMap.class);
        assertNotNull(data);
        assertTrue(data.getString("serverTime").matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}$"));
        assertNotNull(data.get("walnut"));
    }

    @Test
    public void test_allow_ips_compares_tcp_peer_not_forwarded_for() {
        String auth = "Bearer secret-token";
        String path = "/wnode/v1/ping";

        // getRemoteHost 是 TCP 对端，即使 remoteAddr 看起来是本机（X-Forwarded-For）也不放行
        MockWnMvcRequest spoofed = MockWnMvcRequest.builder()
                                                    .method("GET")
                                                    .path(path)
                                                    .remoteHost("10.0.0.9")
                                                    .remoteAddr("127.0.0.1")
                                                    .header("X-Forwarded-For", "127.0.0.1")
                                                    .header("Authorization", auth)
                                                    .build();
        assertFailure(dispatch(spoofed),
                      "e.wnode.auth.not_allowed");

        conf.set("wnode-allow-ips", "10.0.0.9");
        MockWnMvcResponse ok = dispatch(path, null, auth, "10.0.0.9");
        assertTrue(ok.bodyString(), body(ok).getBoolean("ok"));

        conf.set("wnode-allow-ips", "localhost");
        MockWnMvcResponse local = dispatch(path, null, auth, "127.0.0.1");
        assertTrue(local.bodyString(), body(local).getBoolean("ok"));
    }

    @Test
    public void test_allow_ips_does_not_fall_back_to_forwarded_addr_for_hostname_peer() {
        String auth = "Bearer secret-token";
        String path = "/wnode/v1/ping";
        conf.set("wnode-allow-ips", "127.0.0.1");

        // remoteHost 不是 IP 字面量时，不能回退到可能被 X-Forwarded-For 改写的 remoteAddr
        MockWnMvcRequest hostnamePeer = MockWnMvcRequest.builder()
                                                        .method("GET")
                                                        .path(path)
                                                        .remoteHost("workstation.local")
                                                        .remoteAddr("127.0.0.1")
                                                        .header("X-Forwarded-For", "127.0.0.1")
                                                        .header("Authorization", auth)
                                                        .build();
        assertFailure(dispatch(hostnamePeer), "e.wnode.auth.not_allowed");
    }

    @Test
    public void test_config_disabled_and_invalid() throws Exception {
        String auth = "Bearer secret-token";
        String path = "/wnode/v1/ping";

        conf.set("wnode-enabled", "false");
        assertFailure(dispatch(path, null, auth, "127.0.0.1"), "e.wnode.config.disabled");

        conf.set("wnode-enabled", "maybe");
        assertFailure(dispatch(path, null, auth, "127.0.0.1"), "e.wnode.config.invalid");

        conf.set("wnode-enabled", "true");
        conf.set("wnode-allow-ips", "not-an-ip");
        assertFailure(dispatch(path, null, auth, "127.0.0.1"), "e.wnode.config.invalid");

        conf.set("wnode-allow-ips", "127.0.0.1");
        Files.write(tokenFile, new byte[0]);
        assertFailure(dispatch(path, null, auth, "127.0.0.1"), "e.wnode.config.invalid");

        Files.write(tokenFile, "first\nsecond".getBytes(StandardCharsets.UTF_8));
        assertFailure(dispatch(path, null, auth, "127.0.0.1"), "e.wnode.config.invalid");

        Files.delete(tokenFile);
        assertFailure(dispatch(path, null, auth, "127.0.0.1"), "e.wnode.config.invalid");
    }

    @Test
    public void test_token_file_is_reread_each_request() throws Exception {
        String path = "/wnode/v1/ping";
        Files.write(tokenFile, "new-token".getBytes(StandardCharsets.UTF_8));

        assertFailure(dispatch(path, null, "Bearer secret-token", "127.0.0.1"),
                      "e.wnode.auth.invalid_token");
        MockWnMvcResponse ok = dispatch(path, null, "Bearer new-token", "127.0.0.1");
        assertTrue(body(ok).getBoolean("ok"));
    }

    @Test
    public void test_info_schema_init_routes_and_bad_params() {
        String auth = "Bearer secret-token";
        conf.set("wnode-allow-ips", "127.0.0.1,localhost,::1");

        assertFailure(dispatch("/wnode/v1/info", null, auth, "127.0.0.1"),
                      "e.wnode.info.bad_req");
        assertFailure(dispatch("/wnode/v1/info",
                               "domain=demo&reload-schema=perhaps",
                               auth,
                               "127.0.0.1"),
                      "e.wnode.info.bad_req");
        assertFailure(dispatch("/wnode/v1/schema", null, auth, "127.0.0.1"),
                      "e.wnode.schema.bad_req");
        assertFailure(dispatch("/wnode/v1/init", null, auth, "127.0.0.1"),
                      "e.wnode.init.bad_req");

        MockWnMvcResponse missing = dispatch("/wnode/v1/does-not-exist", null, null, "127.0.0.1");
        assertFalse(missing.bodyString().contains("e.wnode."));
    }

}
