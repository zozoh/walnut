package com.site0.walnut.ext.net.mailx.hdl;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.nutz.json.Json;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.box.WnServiceHolder;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.io.WnRace;
import com.site0.walnut.core.bean.WnIoObj;
import com.site0.walnut.ext.net.mailx.MailxContext;
import com.site0.walnut.ext.net.mailx.bean.MailFSConfig;
import com.site0.walnut.ext.net.mailx.bean.MailxConfig;
import com.site0.walnut.impl.box.JvmBoxOutput;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.util.WnStop;
import com.site0.walnut.util.ZParams;

/**
 * #507: mailx @fs 按封处理的循环遇到停机信号时，必须在「下一封开始之前」退出。
 * <p>
 * 用 mock 的 sys.io 起一个最小的收件箱，不依赖 Mongo/Redis/真实 mailbox：
 * 正常路径钉住「N 封全处理」，停机路径钉住「只处理到信号发生时那一封，其余原地不动」。
 * <p>
 * 本类在修复前就是基线：正常路径应当绿，两个 stop 用例应当红（证明它们真的能
 * 观察到循环是否提前退出）。
 */
public class MailxFsStopTest {

    static final String HOME = "/home/tester";

    static final String FS_HOME = "/home/tester/mailx-s3";

    WnIo io;

    WnSystem sys;

    ByteArrayOutputStream out;

    MailxContext fc;

    List<WnObj> mails;

    AtomicInteger reads;

    @Before
    public void setup() {
        WnStop.reset();

        NutMap env = new NutMap();
        env.put("HOME", HOME);
        env.put("PWD", HOME);

        WnSession se = mock(WnSession.class);
        when(se.getEnv()).thenReturn(env);

        io = mock(WnIo.class);

        WnObj oFsHome = mock(WnObj.class);
        when(io.fetch(isNull(), eq(FS_HOME))).thenReturn(oFsHome);

        WnObj oInbox = mock(WnObj.class);
        when(io.check(oFsHome, "INBOX/")).thenReturn(oInbox);

        mails = new ArrayList<>();
        reads = new AtomicInteger();
        when(io.getChildren(oInbox, null)).thenReturn(mails);

        sys = new WnSystem(new WnServiceHolder());
        sys.io = io;
        sys.session = se;
        out = new ByteArrayOutputStream();
        sys.out = new JvmBoxOutput(out);

        MailFSConfig fs = new MailFSConfig();
        fs.setHome(FS_HOME);
        // 归档逻辑是既有行为，跟着一起钉住（"不改归档"）
        fs.setArchivePrefix("'ARCHIVE'/yyyy/MM/dd");

        MailxConfig conf = new MailxConfig();
        conf.fs = fs;

        fc = new MailxContext();
        fc.config = conf;
    }

    @After
    public void cleanup() {
        // 全局静态量：用完必须清，否则污染同一 JVM 里的其它用例
        WnStop.reset();
    }

    @Test(timeout = 20000)
    public void normal_all_mails_processed() {
        for (int i = 0; i < 5; i++) {
            addMail(i);
        }
        stubOutputObjects(null);

        runWithJson();

        assertEquals("N=5 且没有停机信号，5 封都应当生成输出对象", 5, outputCount());
        verify(io, times(5)).move(any(WnObj.class), anyString());
    }

    @Test(timeout = 20000)
    public void stop_before_loop_leaves_all_in_inbox() {
        for (int i = 0; i < 5; i++) {
            addMail(i);
        }
        stubOutputObjects(null);

        WnStop.request();
        runWithJson();

        assertEquals("#507: 信号已置位时，一封都不该开始处理", 0, outputCount());
        verify(io, never()).readText(any(WnObj.class));
        verify(io, never()).move(any(WnObj.class), anyString());
    }

    @Test(timeout = 20000)
    public void stop_mid_loop_finishes_current_mail_only() {
        for (int i = 0; i < 5; i++) {
            addMail(i);
        }
        // 处理完第 2 封（i=1）之后收到信号：第 3 封（i=2）开始前应当 break
        stubOutputObjects(2);

        runWithJson();

        assertEquals("#507: 只处理到信号发生时那一封，剩余 3 封留在 inbox", 2, outputCount());
        assertEquals("每封只读一次 MIME", 2, mailsReadCount());
        verify(io, times(2)).move(any(WnObj.class), anyString());
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private void addMail(int i) {
        WnObj o = mock(WnObj.class);
        when(o.name()).thenReturn("mail-" + i + ".eml");
        when(o.toString()).thenReturn("mail-" + i + ".eml");
        doAnswer(inv -> {
            reads.incrementAndGet();
            return eml(i);
        }).when(io).readText(o);
        mails.add(o);
    }

    static String eml(int i) {
        return "From: sender" + i + "@test.com\n"
               + "To: rcpt" + i + "@test.com\n"
               + "Subject: mail-" + i + "\n"
               + "Message-ID: <m" + i + "@test.com>\n"
               + "Date: Mon, 01 Dec 2026 10:00:0" + (i % 10) + " +0800\n"
               + "Content-Type: text/plain; charset=utf-8\n"
               + "\n"
               + "hello " + i + "\n";
    }

    /**
     * @param stopAfter
     *            第几次 createIfExists 之后置停机信号；null 表示不置
     */
    private void stubOutputObjects(Integer stopAfter) {
        when(io.createIfNoExists(isNull(), anyString(), eq(WnRace.DIR))).thenAnswer(inv -> {
            WnIoObj d = new WnIoObj();
            d.name("out");
            d.put("ph", inv.getArgument(1));
            return d;
        });

        AtomicInteger created = new AtomicInteger();
        doAnswer(inv -> {
            String path = inv.getArgument(1);
            if (null != stopAfter && created.incrementAndGet() == stopAfter) {
                WnStop.request();
            }
            WnIoObj o = new WnIoObj();
            o.name(path.substring(path.lastIndexOf('/') + 1));
            o.put("ph", path);
            return o;
        }).when(io).createIfExists(any(WnObj.class), anyString(), eq(WnRace.FILE));
    }

    private void runWithJson() {
        String[] args = new String[]{"-to", "~/.mailx-out/${title}.txt", "-json"};
        ZParams params = ZParams.parse(args, "^(html)$");
        new mailx_fs().process(sys, fc, params);
    }

    private int outputCount() {
        String json = out.toString();
        List<?> list = Json.fromJson(List.class, json);
        return list.size();
    }

    private int mailsReadCount() {
        return reads.get();
    }
}
