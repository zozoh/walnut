package com.site0.walnut.ext.media.ooml;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.nutz.json.Json;
import org.nutz.lang.util.NutBean;
import org.nutz.web.WebException;

import com.site0.walnut.cheap.dom.CheapDocument;
import com.site0.walnut.cheap.dom.CheapElement;
import com.site0.walnut.cheap.xml.CheapXmlParsing;
import com.site0.walnut.ext.media.ooml.util.OomlRowMapping;
import com.site0.walnut.ooml.xlsx.XlsxRow;
import com.site0.walnut.ooml.xlsx.XlsxRowBean;

public class OomlRowMappingTest {

    private XlsxRowBean rowBean(int rowNo, String value) {
        String xml = String.format(
                                     "<worksheet><sheetData><row r=\"%d\">"
                                                       + "<c r=\"A%d\" t=\"str\"><v>%s</v></c>"
                                                       + "</row></sheetData></worksheet>",
                                     rowNo,
                                     rowNo,
                                     value);
        CheapDocument doc = new CheapDocument("worksheet");
        CheapXmlParsing parser = new CheapXmlParsing(doc);
        doc = parser.parseDoc(xml);
        CheapElement rowEl = doc.findElement(e -> e.isTagName("row"));
        XlsxRow row = new XlsxRow(null, rowEl);
        assertEquals(rowNo, row.getRowIndex());

        Map<String, String> header = new HashMap<>();
        header.put("A", "Weight");
        NutBean bean = row.toBean(header);
        assertTrue(bean instanceof XlsxRowBean);
        assertEquals(rowNo, ((XlsxRowBean) bean).getRowIndex());
        assertEquals(value, bean.get("Weight"));
        return (XlsxRowBean) bean;
    }

    private OomlRowMapping mapping(boolean onlyMapping) {
        String json = "{mapping:{Weight:{name:'总重',tmpl:'${Weight<double:0.###>?}'}}}";
        OomlRowMapping mapping = Json.fromJson(OomlRowMapping.class, json);
        mapping.ready(null, null, new HashMap<>());
        return mapping;
    }

    private void assertRowError(boolean onlyMapping) {
        List<NutBean> beans = new ArrayList<>();
        beans.add(rowBean(4, "13.5"));
        beans.add(rowBean(5, "13..5"));

        OomlContext fc = new OomlContext();
        fc.mapping = mapping(onlyMapping);
        fc.onlyMapping = onlyMapping;

        try {
            fc.tranlateBeans(beans);
            fail("Translate rows should fail when onlyMapping=" + onlyMapping);
        }
        catch (WebException e) {
            assertEquals("e.ooml.beans.invalidRow", e.getKey());
            String msg = e.toString();
            assertTrue(msg, msg.contains("row[5]"));
            assertFalse(msg, msg.contains("row[4]"));
            assertTrue(msg, msg.contains("field[Weight]"));
            assertTrue(msg, msg.contains("name[总重]"));
            assertTrue(msg, msg.contains("13..5"));
            assertTrue(msg, msg.contains("double"));
            assertTrue(msg, msg.contains("e.tmpl.value.invalid"));
            assertTrue(msg, msg.contains("e.bean.mapping.invalid"));
        }
    }

    @Test
    public void test_only_mapping_row_context() {
        assertRowError(true);
    }

    @Test
    public void test_all_mapping_row_context() {
        assertRowError(false);
    }

    @Test
    public void test_rows_ok() {
        List<NutBean> beans = new ArrayList<>();
        beans.add(rowBean(4, "13.5"));

        OomlContext fc = new OomlContext();
        fc.mapping = mapping(true);
        fc.onlyMapping = true;

        List<NutBean> re = fc.tranlateBeans(beans);
        assertEquals(1, re.size());
        assertEquals("13.5", re.get(0).getString("总重"));
    }

}
