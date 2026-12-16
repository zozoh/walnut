package com.site0.walnut.ext.media.sheet.impl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.LinkedList;
import java.util.List;

import org.nutz.castor.Castors;

import org.nutz.lang.Streams;
import com.site0.walnut.util.Ws;
import org.nutz.lang.util.NutBean;
import org.nutz.lang.util.NutMap;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.media.sheet.util.CsvUtil;

public class CsvSheetHandler extends AbstractSheetHandler {

    @Override
    public SheetResult read(InputStream ins, NutMap conf) {
        String sep = conf.getString("sep", ",");
        char[] sep_cs = sep.toCharArray();

        // 准备返回
        List<NutBean> list = new LinkedList<>();

        // 首先按行读取
        BufferedReader br = Streams
            .buffr(new InputStreamReader(ins, java.nio.charset.StandardCharsets.UTF_8));
        String line;
        try {
            // 读取首行，作为键
            line = br.readLine();
            if (null == line) {
                return new SheetResult(list);
            }
            // String[] keys = Ws.split(line, false, true, sep_cs);
            String[] keys = CsvUtil.splitLineAsArray(line, sep_cs);

            // 读取后续的行
            while (null != (line = br.readLine())) {
                // String[] ss = Ws.split(line, false, true, sep_cs);
                String[] ss = CsvUtil.splitLineAsArray(line, sep_cs);
                int len = Math.min(keys.length, ss.length);
                NutMap map = new NutMap();
                for (int i = 0; i < len; i++) {
                    String key = Ws.trim(keys[i]);
                    String val = Ws.trim(ss[i]);
                    map.put(key, val);
                }
                list.add(map);
            }
        }
        catch (IOException e) {
            throw Er.wrap(e);
        }
        return new SheetResult(list);
    }

    @Override
    public void write(OutputStream ops, List<NutBean> list, List<String> headKeys, NutMap conf) {
        String sep = conf.getString("sep", ",");
        boolean noheader = conf.getBoolean("noheader", false);
        String emptyCell = conf.getString("emptyCell", "--");

        // 至少得有一个对象吧
        if (null == list || list.isEmpty())
            return;

        // 第一个对象的 key 作为标题栏吧
        String[] keys = null; // 准备用第一个对象的 Key 来归纳列标题
        if (!noheader) {
            // 指定了标题栏
            if (null != headKeys && !headKeys.isEmpty()) {
                keys = headKeys.toArray(new String[headKeys.size()]);
            }
            // 用第一个对象的键作为标题栏
            else {
                NutBean first = list.get(0);
                keys = first.keySet().toArray(new String[first.size()]);
            }
        }

        Writer writer = new OutputStreamWriter(ops, java.nio.charset.StandardCharsets.UTF_8);

        try {
            String line;
            // 输出标题栏
            if (!noheader) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < keys.length; i++) {
                    if (i > 0)
                        sb.append(sep);
                    sb.append(__escapeCsv(keys[i], sep));
                }
                line = sb.append("\n").toString();
                writer.write(line);
            }

            // 依次输出
            int i = 1;
            int len = list.size();
            for (NutBean map : list) {
                // 日志
                this._on_process(i++, len, map);

                // 准备输出
                StringBuilder sb = new StringBuilder();
                for (int x = 0; x < keys.length; x++) {
                    if (x > 0)
                        sb.append(sep);
                    String key = keys[x];
                    Object val = map.get(key);
                    // 空值
                    if (null == val) {
                        val = emptyCell;
                    }
                    // 按 CSV 规则转义
                    else {
                        val = Castors.me().castToString(val);
                    }
                    sb.append(__escapeCsv((String) val, sep));
                }
                line = sb.append("\n").toString();
                // 写入
                writer.write(line);
            }
            // 结束日志
            this._on_end(len);
        }
        catch (IOException e) {
            throw Er.wrap(e);
        }
        finally {
            Streams.safeFlush(writer);
        }
    }

    private String __escapeCsv(String str, String sep) {
        if (null == str) {
            return "";
        }
        boolean needQuote = false;
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            if ('"' == c
                || '\r' == c
                || '\n' == c
                || ' ' == c
                || '\t' == c
                || sep.indexOf(c) >= 0) {
                needQuote = true;
                break;
            }
        }
        if (!needQuote) {
            return str;
        }
        return "\"" + str.replace("\"", "\"\"") + "\"";
    }

}
