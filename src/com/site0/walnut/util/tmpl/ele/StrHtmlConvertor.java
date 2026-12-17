package com.site0.walnut.util.tmpl.ele;

/**
 * 将字符串做 HTML 转义，并把换行符转换为 <code>&lt;br&gt;</code>
 * <ul>
 * <li>先转义：<code>&amp;</code>、<code>&lt;</code>、<code>&gt;</code>、<code>"</code>、<code>'</code>
 * <li>再统一换行符：<code>\r\n</code> / <code>\r</code> → <code>\n</code>，<code>\n</code> → <code>&lt;br&gt;</code>
 * </ul>
 * 
 * @author zozoh(zozohtnt@gmail.com)
 */
class StrHtmlConvertor implements StrEleConvertor {

    @Override
    public String process(String str) {
        if (null == str) {
            return null;
        }
        // 先处理 &，避免把后续转义产生的 & 再转义一次
        String re = str.replace("&", "&amp;")
                       .replace("<", "&lt;")
                       .replace(">", "&gt;")
                       .replace("\"", "&quot;")
                       .replace("'", "&#39;");
        // 统一换行符
        re = re.replace("\r\n", "\n").replace("\r", "\n");
        // 换行转 <br>
        return re.replace("\n", "<br>");
    }

}
