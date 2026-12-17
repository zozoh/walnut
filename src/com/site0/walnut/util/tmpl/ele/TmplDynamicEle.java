package com.site0.walnut.util.tmpl.ele;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.nutz.castor.Castors;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.util.Ws;
import org.nutz.lang.util.NutBean;
import org.nutz.lang.util.NutMap;
import org.nutz.mapl.Mapl;
import com.site0.walnut.util.tmpl.WnTmplRenderContext;

public abstract class TmplDynamicEle implements TmplEle {

    private String content;

    private String _type;

    protected String key;

    // 标识键是否包括 '[' ']' 或者 '.' 等可以被 Mapl 解析的取值路径
    private boolean _is_key_as_path;

    private String _org_fmt;

    private String _dft_val;

    private String _dft_key;

    protected String fmt;

    protected TmplDynamicEle() {}

    protected TmplDynamicEle(String type,
                             String key,
                             String fmt,
                             String dft_str) {
        this._type = type;
        this.key = key;
        this._is_key_as_path = key
            .indexOf('.') > 0 || (key.indexOf('[') > 0 && key.indexOf(']') > 0);
        this._org_fmt = fmt;

        // 默认值取 key @xxx
        if (!Ws.isBlank(dft_str)
            && (dft_str.startsWith("@") || dft_str.startsWith("="))) {
            this._dft_key = dft_str.substring(1);
        }
        // 默认值是静态的
        else {
            this._dft_val = dft_str;
        }
    }

    public String toString() {
        StringBuilder sb = new StringBuilder("${").append(key);
        if (null != _type) {
            sb.append('<').append(_type);
            if (null != _org_fmt) {
                sb.append(':').append(_org_fmt);
            }
            sb.append('>');
        }
        // 默认键
        if (null != _dft_key) {
            sb.append('?').append('@').append(_dft_key);
        }
        // 默认值
        else if (null != _dft_val) {
            sb.append('?').append(_dft_val);
        }
        return sb.append('}').toString();
    }

    @Override
    public void join(WnTmplRenderContext rc) {
        // 看看有没有值
        Object val = __get_val(rc.context, key);

        // 试图用默认键取值
        if (null == val) {
            // 默认键
            if (null != _dft_key) {
                val = __get_val(rc.context, _dft_key);
            }
            // 默认值
            else if (null != _dft_val) {
                val = _dft_val;
            }
        }

        // 转换成字符串
        String str = _val(val);

        // 如果木值
        if (null == str) {
            if (rc.showKey) {
                rc.out.append("${").append(key).append('}');
            }
        }
        // 否则填充
        else {
            rc.out.append(str);
        }
    }

    @SuppressWarnings("unchecked")
    private Object __get_val(Object context, String k) {
        // 防空
        if (null == context) {
            return null;
        }
        // Map
        if (context instanceof Map<?, ?>) {
            NutMap map = NutMap.WRAP((Map<String, Object>) context);
            return __get_val_from(map, k);
        }
        // 集合
        if (context instanceof Collection<?>) {
            Collection<?> col = (Collection<?>) context;
            List<Object> vals = new ArrayList<>(col.size());
            for (Object ele : col) {
                Object v = __get_val(ele, k);
                if (null != v) {
                    vals.add(v);
                }
            }
            return vals;
        }
        // 数组
        else if (context.getClass().isArray()) {
            int len = Array.getLength(context);
            List<Object> vals = new ArrayList<>(len);
            for (int i = 0; i < len; i++) {
                Object ele = Array.get(context, i);
                Object v = __get_val(ele, k);
                if (null != v) {
                    vals.add(v);
                }
            }
            return vals;
        }
        // 不可获取的值
        return null;
    }

    private Object __get_val_from(NutBean bean, String k) {
        // 得到值
        Object val = bean.getOr(k);

        // 如果没值，看看是否需要用 mapl 搞一下
        if (null == val && _is_key_as_path) {
            val = Mapl.cell(bean, k);
        }
        return val;
    }

    protected abstract String _val(Object val);

    /**
     * 将值转换成数字。转换失败时，抛出一个带模板信息的业务错误， 方便定位是哪个模板、哪个字段、什么原始值以及目标数字类型。
     *
     * @param val
     *            原始值
     * @param cls
     *            目标 Java 类型
     * @param numType
     *            模板声明的数字类型名（int/long/float/double）
     * @return 转换后的数字
     */
    protected <T> T __cast_num(Object val, Class<T> cls, String numType) {
        try {
            return Castors.me().castTo(val, cls);
        }
        catch (Exception e) {
            throw Er.create(e,
                            "e.tmpl.value.invalid",
                            String.format("Template[%s] key[%s] value[%s] cannot be converted to %s",
                                          this.toString(),
                                          this.key,
                                          val,
                                          numType));
        }
    }

    public String getKey() {
        return key;
    }

    @Override
    public boolean isDynamic() {
        return true;
    }

    @Override
    public String getContent() {
        return this.content;
    }

    public TmplDynamicEle setContent(String content) {
        this.content = content;
        return this;
    }

}
