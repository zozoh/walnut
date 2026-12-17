package com.site0.walnut.util.bean;

import static org.junit.Assert.*;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;
import org.nutz.lang.util.NutMap;
import org.nutz.web.WebException;

public class WnBeanMappingTest {

    private WnBeanMapping mapping() {
        NutMap fld = new NutMap();
        fld.setv("name", "总重");
        fld.setv("tmpl", "${Weight<double:0.###>?}");
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("Weight", fld);

        WnBeanMapping mapping = new WnBeanMapping();
        mapping.setFields(fields, null, null);
        return mapping;
    }

    private void assertMappingError(boolean onlyMapping) {
        WnBeanMapping mapping = mapping();
        NutMap bean = new NutMap().setv("Weight", "13..5");
        try {
            mapping.translate(bean, onlyMapping);
            fail("Mapping should fail when onlyMapping=" + onlyMapping);
        }
        catch (WebException e) {
            assertEquals("e.bean.mapping.invalid", e.getKey());
            String msg = e.toString();
            assertTrue(msg, msg.contains("field[Weight]"));
            assertTrue(msg, msg.contains("name[总重]"));
            assertTrue(msg, msg.contains("13..5"));
            assertTrue(msg, msg.contains("double"));
            assertTrue(msg, msg.contains("e.tmpl.value.invalid"));
        }
    }

    @Test
    public void test_only_mapping_tmpl_invalid() {
        assertMappingError(true);
    }

    @Test
    public void test_all_tmpl_invalid() {
        assertMappingError(false);
    }

    @Test
    public void test_only_mapping_tmpl_ok() {
        WnBeanMapping mapping = mapping();
        NutMap bean = new NutMap().setv("Weight", "13.5");
        NutMap re = (NutMap) mapping.translate(bean, true);
        assertEquals("13.5", re.getString("总重"));
    }

}
