package com.site0.walnut.ext.sys.wnode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;
import org.nutz.web.WebException;

import com.site0.walnut.WnVersion;
import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.ext.sys.wnode.bean.WNodePingInfo;

/**
 * 不依赖数据库 / MongoDB 的纯单元测试：探活、输入校验、时间格式。
 */
public class WNodeServiceTest {

    @Test
    public void test_ping() {
        WNodeService service = new WNodeService(new WnServiceHolder());

        WNodePingInfo data = service.ping();
        String serverTime = data.getServerTime();
        assertNotNull(serverTime);
        assertTrue(serverTime.matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}$"));

        assertEquals(WnVersion.get(), data.getWalnut().getVersion());
        assertEquals(WnVersion.alias(), data.getWalnut().getAlias());
    }

    @Test
    public void test_info_bad_req() {
        WNodeService service = new WNodeService(new WnServiceHolder());
        try {
            service.info("", false, false);
            fail("should throw e.wnode.info.bad_req");
        }
        catch (WebException e) {
            assertTrue(e.isKey("e.wnode.info.bad_req"));
        }
    }

    @Test
    public void test_schema_bad_req() {
        WNodeService service = new WNodeService(new WnServiceHolder());
        try {
            service.schema(new ArrayList<String>(), false);
            fail("should throw e.wnode.schema.bad_req");
        }
        catch (WebException e) {
            assertTrue(e.isKey("e.wnode.schema.bad_req"));
        }
    }

    @Test
    public void test_init_bad_req() {
        WNodeService service = new WNodeService(new WnServiceHolder());
        try {
            service.init(new ArrayList<String>());
            fail("should throw e.wnode.init.bad_req");
        }
        catch (WebException e) {
            assertTrue(e.isKey("e.wnode.init.bad_req"));
        }
    }

    @Test
    public void test_domain_name() {
        assertEquals("demo", WNodeNames.checkDomain(" demo ", "e.wnode.info.bad_req"));
        try {
            WNodeNames.checkDomain("a/b", "e.wnode.info.bad_req");
            fail("should throw for path separator");
        }
        catch (WebException e) {
            assertTrue(e.isKey("e.wnode.info.bad_req"));
        }
    }

    @Test
    public void test_domain_list_in_main_args() {
        List<String> domains = WNodeNames.checkDomains(new String[]{"demo1", "demo2"},
                                                       "e.wnode.schema.bad_req");
        assertEquals(Arrays.asList("demo1", "demo2"), domains);

        List<String> more = WNodeNames.checkDomains(new String[]{"demo1,demo2"},
                                                    "e.wnode.schema.bad_req");
        assertEquals(Arrays.asList("demo1", "demo2"), more);

        try {
            WNodeNames.checkDomains(new String[0], "e.wnode.schema.bad_req");
            fail("should throw when no domain");
        }
        catch (WebException e) {
            assertTrue(e.isKey("e.wnode.schema.bad_req"));
        }
    }

    @Test
    public void test_time() {
        assertEquals("1970-01-01T00:00:00", WNodeTime.utc(0));
        assertTrue(WNodeTime.serverTime().matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}$"));
    }

}
