package com.site0.walnut.ooml.xlsx;

import org.nutz.lang.util.NutMap;

/**
 * 一行工作表数据对应的 Bean。
 * <p>
 * 除了单元格内容外，还携带该行在 Excel 中的行号（{@link XlsxRow#getRowIndex()}）， 便于在映射/转换失败时定位具体行。
 */
public class XlsxRowBean extends NutMap {

    private static final long serialVersionUID = 1L;

    private int rowIndex;

    public XlsxRowBean(int rowIndex) {
        this.rowIndex = rowIndex;
    }

    public int getRowIndex() {
        return rowIndex;
    }

}
