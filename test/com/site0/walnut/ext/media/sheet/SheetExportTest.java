package com.site0.walnut.ext.media.sheet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Test;
import org.nutz.lang.util.NutBean;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.ext.media.sheet.impl.CsvSheetHandler;
import com.site0.walnut.ext.media.sheet.impl.XlsxSheetHandler;

/**
 * bunya#126 / walnut#512：sheet 导出回归
 */
public class SheetExportTest {

    private List<NutBean> sampleRows() {
        NutMap row = new NutMap();
        row.put("id", "1");
        row.put("payload", "{\"name\":\"Tom,Jr\"}");
        return Arrays.<NutBean>asList(row);
    }

    @Test
    public void csv_write_escapes_json_field() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new CsvSheetHandler().write(out,
                                    sampleRows(),
                                    Arrays.asList("id", "payload"),
                                    new NutMap());
        String csv = new String(out.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("id,payload\n"
                     + "1,\"{\"\"name\"\":\"\"Tom,Jr\"\"}\"\n",
                     csv);
        assertFalse("不能再把英文双引号替换成弯引号", csv.contains("“"));
    }

    @Test
    public void csv_write_escapes_header() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NutMap row = new NutMap();
        row.put("id", "1");
        row.put("a,b", "x");
        new CsvSheetHandler().write(out,
                                    Arrays.<NutBean>asList(row),
                                    Arrays.asList("id", "a,b"),
                                    new NutMap());
        String csv = new String(out.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("id,\"a,b\"\n1,x\n", csv);
    }

    @Test
    public void xlsx_write_produces_ooxml() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new XlsxSheetHandler().write(out,
                                     sampleRows(),
                                     Arrays.asList("id", "payload"),
                                     new NutMap());
        byte[] bytes = out.toByteArray();
        assertTrue("xlsx 应是 OOXML 压缩包而不是 xls 二进制",
                   bytes.length > 2 && bytes[0] == 'P' && bytes[1] == 'K');
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertTrue("应由 POI XSSFWorkbook 打开", wb instanceof XSSFWorkbook);
            assertEquals("1", wb.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
        }
    }
}
