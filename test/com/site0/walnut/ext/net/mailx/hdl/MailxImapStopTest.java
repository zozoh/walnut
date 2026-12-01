package com.site0.walnut.ext.net.mailx.hdl;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.Date;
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
import com.site0.walnut.ext.net.mailx.bean.MailxConfig;
import com.site0.walnut.ext.net.mailx.bean.MailxImapConifg;
import com.site0.walnut.ext.net.mailx.provider.MailStoreProvider;
import com.site0.walnut.ext.net.mailx.provider.MailStoreProviders;
import com.site0.walnut.impl.box.JvmBoxOutput;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.login.session.WnSession;
import com.site0.walnut.util.WnStop;
import com.site0.walnut.util.ZParams;
import com.sun.mail.imap.IMAPFolder;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

/**
 * #507: mailx @imap 按封处理的循环遇到停机信号时，必须在「下一封开始之前」退出。
 * <p>
 * 不连真 IMAP：把 {@link MailStoreProviders} 换成一个返回 mock Store/IMAPFolder 的实例，
 * 消息用真实的 MimeMessage。这样能直接观察循环处理了几封，以及退出后 store 是否仍然关闭。
 */
public class MailxImapStopTest {

    static final String HOME = "/home/tester";

    static Field PROVIDERS_FIELD;

    static {
        try {
            PROVIDERS_FIELD = MailStoreProviders.class.getDeclaredField("_me");
            PROVIDERS_FIELD.setAccessible(true);
        }
        catch (NoSuchFieldException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    MailStoreProviders oldProviders;

    MailStoreProviders providers;

    MailStoreProvider provider;

    Store store;

    IMAPFolder folder;

    WnIo io;

    WnSystem sys;

    ByteArrayOutputStream out;

    MailxContext fc;

    AtomicInteger processed;

    @Before
    public void setup() throws Exception {
        WnStop.reset();

        // 1) 把 IMAP 交互换成假的
        oldProviders = (MailStoreProviders) PROVIDERS_FIELD.get(null);
        providers = mock(MailStoreProviders.class);
        provider = mock(MailStoreProvider.class);
        when(providers.createDefaultProvider(any(WnSystem.class))).thenReturn(provider);
        when(providers.createProvider(any(WnSystem.class), anyString())).thenReturn(provider);
        PROVIDERS_FIELD.set(null, providers);

        Session mailSession = Session.getInstance(new java.util.Properties(), null);
        when(provider.createSession(any(MailxImapConifg.class))).thenReturn(mailSession);
        store = mock(Store.class);
        when(provider.createStrore(eq(mailSession), any(MailxImapConifg.class))).thenReturn(store);
        folder = mock(IMAPFolder.class);
        when(store.getFolder("INBOX")).thenReturn(folder);

        // 2) 假的 walnut 环境
        NutMap env = new NutMap();
        env.put("HOME", HOME);
        env.put("PWD", HOME);

        WnSession se = mock(WnSession.class);
        when(se.getEnv()).thenReturn(env);

        io = mock(WnIo.class);

        sys = new WnSystem(new WnServiceHolder());
        sys.io = io;
        sys.session = se;
        out = new ByteArrayOutputStream();
        sys.out = new JvmBoxOutput(out);

        MailxImapConifg imap = new MailxImapConifg();
        imap.setInboxName("INBOX");

        MailxConfig conf = new MailxConfig();
        conf.imap = imap;

        fc = new MailxContext();
        fc.config = conf;
    }

    @After
    public void cleanup() throws Exception {
        PROVIDERS_FIELD.set(null, oldProviders);
        // 全局静态量：用完必须清，否则污染同一 JVM 里的其它用例
        WnStop.reset();
    }

    @Test(timeout = 20000)
    public void normal_all_mails_processed() throws Exception {
        givenMessages(5);
        stubOutputObjects(null);

        runWithJson();

        assertEquals("N=5 且没有停机信号，5 封都应当生成输出对象", 5, outputCount());
        assertEquals("每封只处理一次", 5, processed.get());
        verify(store, times(1)).close();
    }

    @Test(timeout = 20000)
    public void stop_before_loop_leaves_all_on_server() throws Exception {
        givenMessages(5);
        stubOutputObjects(null);

        WnStop.request();
        runWithJson();

        assertEquals("#507: 信号已置位时，一封都不该开始处理", 0, outputCount());
        assertEquals("一封都不该处理", 0, processed.get());
        // 即使一封没处理，收尾也必须照常：store 还是要关
        verify(store, times(1)).close();
    }

    @Test(timeout = 20000)
    public void stop_mid_loop_finishes_current_mail_only() throws Exception {
        givenMessages(5);
        // 处理完第 2 封（i=1）之后收到信号：第 3 封（i=2）开始前应当 break
        stubOutputObjects(2);

        runWithJson();

        assertEquals("#507: 只处理到信号发生时那一封，其余留在服务器", 2, outputCount());
        assertEquals("每封只处理一次", 2, processed.get());
        verify(store, times(1)).close();
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private void givenMessages(int n) throws MessagingException {
        Message[] messages = new Message[n];
        for (int i = 0; i < n; i++) {
            messages[i] = new TestMimeMessage(i);
        }
        when(folder.search(any())).thenReturn(messages);
    }

    private void stubOutputObjects(Integer stopAfter) {
        when(io.createIfNoExists(isNull(), anyString(), eq(WnRace.DIR))).thenAnswer(inv -> {
            WnIoObj d = new WnIoObj();
            d.name("out");
            d.put("ph", inv.getArgument(1));
            return d;
        });

        processed = new AtomicInteger();
        doAnswer(inv -> {
            String path = inv.getArgument(1);
            int k = processed.incrementAndGet();
            if (null != stopAfter && k == stopAfter) {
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
        ZParams params = ZParams.parse(args, "^(decrypt|or|json|header)$");
        new mailx_imap().process(sys, fc, params);
    }

    private int outputCount() {
        List<?> list = Json.fromJson(List.class, out.toString());
        return list.size();
    }

    /** 只覆盖 getReceivedDate：MimeMessage 默认不解析 Received，直接返回 null 会让上层 NPE。 */
    static class TestMimeMessage extends MimeMessage {

        private final Date received = new Date();

        TestMimeMessage(int i) throws MessagingException {
            super(Session.getInstance(new java.util.Properties(), null));
            setFrom(new InternetAddress("sender" + i + "@test.com"));
            setRecipients(Message.RecipientType.TO,
                          InternetAddress.parse("rcpt" + i + "@test.com"));
            setSubject("mail-" + i, "UTF-8");
            setHeader("Message-ID", "<m" + i + "@test.com>");
            setSentDate(received);
            setContent("hello " + i, "text/plain; charset=utf-8");
            setMessageNumber(i + 1);
        }

        @Override
        public Date getReceivedDate() {
            return received;
        }
    }
}
