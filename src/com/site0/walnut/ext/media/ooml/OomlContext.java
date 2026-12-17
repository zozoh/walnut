package com.site0.walnut.ext.media.ooml;

import java.util.ArrayList;
import java.util.List;
import org.nutz.lang.util.NutBean;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.media.ooml.util.OomlRowMapping;
import com.site0.walnut.impl.box.JvmFilterContext;
import com.site0.walnut.ooml.OomlEntry;
import com.site0.walnut.ooml.OomlPackage;
import com.site0.walnut.ooml.xlsx.XlsxSheet;
import com.site0.walnut.ooml.xlsx.XlsxRowBean;
import com.site0.walnut.ooml.xlsx.XlsxWorkbook;

public class OomlContext extends JvmFilterContext {

    public OomlPackage ooml;

    public XlsxWorkbook workbook;

    public XlsxSheet sheet;

    public OomlRowMapping mapping;

    public boolean onlyMapping;

    public OomlEntry currentEntry;

    public List<NutBean> tranlateBeans(List<NutBean> beans) {
        if (null == mapping) {
            return beans;
        }
        List<NutBean> list = new ArrayList<>(beans.size());
        for (NutBean bean : beans) {
            if (null == bean || bean.isEmpty()) {
                continue;
            }
            NutBean b2;
            try {
                b2 = mapping.toBean(bean, onlyMapping);
            }
            catch (RuntimeException e) {
                throw __row_error(bean, e);
            }
            if (null != b2 && !b2.isEmpty()) {
                list.add(b2);
            }
        }
        return list;
    }

    public NutBean translateBean(NutBean bean) {
        if (null == mapping) {
            return bean;
        }
        try {
            return mapping.toBean(bean, onlyMapping);
        }
        catch (RuntimeException e) {
            throw __row_error(bean, e);
        }
    }

    /**
     * 给来自工作表的行数据补上 Excel 行号上下文，便于定位映射/模板转换失败的具体行。
     */
    private RuntimeException __row_error(NutBean bean, RuntimeException e) {
        int rowIndex = -1;
        if (bean instanceof XlsxRowBean) {
            rowIndex = ((XlsxRowBean) bean).getRowIndex();
        }
        if (rowIndex > 0) {
            return Er.create(e,
                             "e.ooml.beans.invalidRow",
                             String.format("row[%d]: %s", rowIndex, e.toString()));
        }
        return e;
    }

}
