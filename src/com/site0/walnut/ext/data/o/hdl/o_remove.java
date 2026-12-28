package com.site0.walnut.ext.data.o.hdl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.nutz.lang.util.NutMap;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.ext.data.o.OContext;
import com.site0.walnut.ext.data.o.OFilter;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.util.Ws;
import com.site0.walnut.util.ZParams;

public class o_remove extends OFilter {

    /**
     * meta 里的结构性字段，删了对象就废了，一律挡掉
     */
    private static final String PROTECTED = "^(id|ph|pid|nm|race|ct|lm|sha1|data|d[0-9])$";

    @Override
    protected ZParams parseParams(String[] args) {
        return ZParams.parse(args, "^(dry)$");
    }

    @Override
    protected void process(WnSystem sys, OContext fc, ZParams params) {
        // 收集路径：一个参数里也可以写多条，逗号分隔
        List<String[]> paths = new ArrayList<>();
        for (String val : params.vals) {
            for (String str : Ws.splitIgnoreBlank(val)) {
                String[] segs = Ws.splitIgnoreBlank(str, "\\.");
                if (segs.length > 0) {
                    paths.add(segs);
                }
            }
        }

        // 防守
        if (paths.isEmpty()) {
            return;
        }

        // 操作根（-in），为空就是从顶层开始
        String in = params.getString("in");
        String[] inSegs = Ws.isBlank(in) ? new String[0] : Ws.splitIgnoreBlank(in, "\\.");

        // 先把所有实际路径拼出来，并统一做内置键保护：
        // 这一步在动任何对象之前，所以报错时一个对象也不会被改
        List<String[]> effs = new ArrayList<>(paths.size());
        for (String[] rel : paths) {
            String[] eff = new String[inSegs.length + rel.length];
            System.arraycopy(inSegs, 0, eff, 0, inSegs.length);
            System.arraycopy(rel, 0, eff, inSegs.length, rel.length);

            String top = eff[0];
            if (top.matches(PROTECTED)) {
                throw Er.create("e.o.remove.protected", top);
            }
            effs.add(eff);
        }

        boolean dry = params.is("dry");

        // 依次处理上下文对象
        for (WnObj o : fc.list) {
            // 逐条路径来，前一条删掉的，后一条就看不见了
            for (String[] eff : effs) {
                String keyPath = Ws.join(".", (Object[]) eff);
                boolean hit = __hit(o, eff);

                // 演练：只报告，不落库
                if (dry) {
                    sys.err.println(String.format("[dry] %s: %s -> %s",
                                                  __who(o),
                                                  keyPath,
                                                  hit ? "hit" : "miss"));
                    continue;
                }

                // 没删到就算了，批量处理时不能因为一个对象不符就中断
                if (!hit) {
                    continue;
                }

                // 顶层与嵌套统一：'!' 前缀会让索引器走 $unset，点路径交给 Mongo 自己穿
                NutMap meta = new NutMap();
                meta.put("!" + keyPath, true);
                sys.io.appendMeta(o, meta);
            }
        }
    }

    /**
     * 路径是否命中：中间层必须都是子文档（标量/数组不算），最后一段必须真的存在。
     * 只读内存里的对象，不查库。
     */
    private boolean __hit(WnObj o, String[] eff) {
        Object cur = o;
        for (int i = 0; i < eff.length - 1; i++) {
            if (!(cur instanceof Map)) {
                return false;
            }
            cur = ((Map<?, ?>) cur).get(eff[i]);
        }
        return cur instanceof Map && ((Map<?, ?>) cur).containsKey(eff[eff.length - 1]);
    }

    private String __who(WnObj o) {
        String ph = o.getString("ph");
        return Ws.isBlank(ph) ? o.id() : ph;
    }

}
