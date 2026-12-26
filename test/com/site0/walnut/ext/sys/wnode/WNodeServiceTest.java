package com.site0.walnut.ext.sys.wnode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;

import org.junit.Test;
import org.nutz.lang.util.NutMap;
import org.nutz.web.WebException;

import com.site0.walnut.WNodeService;
import com.site0.walnut.WnVersion;
import com.site0.walnut.api.box.WnServiceHolder;

public class WNodeServiceTest {

    @Test
    public void test_ping() {
        WNodeService service = new WNodeService(new WnServiceHolder());

        NutMap data = service.ping();
        String serverTime = data.getString("serverTime");
        assertNotNull(serverTime);
        assertTrue(serverTime.matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$"));

        NutMap walnut = data.getAs("walnut", NutMap.class);
        assertEquals(WnVersion.get(), walnut.getString("version"));
        assertEquals(WnVersion.alias(), walnut.getString("alias"));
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
    public void test_time() {
        assertEquals("1970-01-01T00:00:00Z", WNodeTime.utc(0));
        assertEquals("1970-01-01T00:00:00", WNodeTime.noOffset(0));
    }

}
