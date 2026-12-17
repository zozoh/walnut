package com.site0.walnut.ext.net.mailx.hdl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.Map;

import org.junit.Test;
import org.nutz.lang.util.NutMap;

import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.ext.net.mailx.MailxContext;
import com.site0.walnut.ext.net.mailx.bean.MailxSmtpConfig;
import com.site0.walnut.ext.net.mailx.bean.WnSmtpMail;
import com.site0.walnut.ext.net.mailx.cmd_mailx;
import com.site0.walnut.ext.net.mailx.impl.WnMailPosting;
import com.site0.walnut.impl.box.JvmFilterExecutor;
import com.site0.walnut.util.ZParams;

import org.simplejavamail.api.email.Email;
import org.simplejavamail.converter.EmailConverter;

/**
 * #514: mailx 支持 @reply-to（Reply-To 邮件头）。
 * <p>
 * 不连 SMTP：用 {@link WnMailPosting#buildEmail} 构造邮件，再转 EML 校验
 * Reply-To 头；覆盖过滤器注册、命令优先级、通道配置默认值、多地址/显示名、
 * 模板变量渲染、以及 toInfo()/toString() 展示。
 */
public class MailxReplyToTest {

    private static ZParams P(String... args) {
        return ZParams.parse(args, null);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void filterRegisteredWithHyphenAlias() throws Exception {
        cmd_mailx cmd = new cmd_mailx();
        Field f = JvmFilterExecutor.class.getDeclaredField("hdls");
        f.setAccessible(true);
        Map<String, ?> hdls = (Map<String, ?>) f.get(cmd);
        assertTrue("mailx_reply_to 应注册为 @reply_to", hdls.containsKey("reply_to"));
        assertTrue("命令行应可直接使用 @reply-to", hdls.containsKey("reply-to"));
        assertTrue("已有过滤器写法不受影响", hdls.containsKey("raw_msg"));
    }

    @Test
    public void filterAddsReplyTo() {
        MailxContext fc = new MailxContext();
        fc.mail = new WnSmtpMail();
        new mailx_reply_to().process(null, fc, P("reply@example.com"));

        assertTrue(fc.mail.hasReplyTo());
        assertEquals("reply@example.com", fc.mail.getReplyTo());
    }

    @Test
    public void filterSupportsMultipleAddressesAndDisplayNames() {
        MailxContext fc = new MailxContext();
        fc.mail = new WnSmtpMail();
        new mailx_reply_to().process(null,
                                     fc,
                                     P("reply1@example.com",
                                       "reply2@example.com=客服",
                                       "Reply Three <reply3@example.com>"));

        assertEquals("reply1@example.com; reply2@example.com=客服; Reply Three <reply3@example.com>",
                     fc.mail.getReplyTo());
    }

    @Test
    public void renderReplyToTemplateVars() {
        WnSmtpMail mail = new WnSmtpMail();
        mail.setReplyTo("${name} <${addr}>");
        mail.render(new NutMap().setv("name", "Support").setv("addr", "support@example.com"));

        assertEquals("Support <support@example.com>", mail.getReplyTo());
    }

    @Test
    public void copyFromAndToInfoAndToString() {
        WnSmtpMail mail = new WnSmtpMail();
        mail.addTo("to@example.com");
        mail.setSubject("hi");
        mail.setContent("hello");
        mail.addReplyTo("reply1@example.com", "reply2@example.com=客服");

        // copyFrom / clone
        WnSmtpMail clone = mail.clone();
        assertEquals(mail.getReplyTo(), clone.getReplyTo());

        // toInfo
        assertEquals(mail.getReplyTo(), mail.toInfo().get("replyTo"));

        // toString
        String text = mail.toString();
        assertTrue(text.contains("Reply-To: reply1@example.com; reply2@example.com=客服"));

        // 未设置时不展示
        WnSmtpMail empty = new WnSmtpMail();
        assertFalse(empty.toInfo().containsKey("replyTo"));
        assertFalse(empty.toString().contains("Reply-To:"));
    }

    @Test
    public void buildEmailUsesCommandReplyToOverSmtpDefault() {
        WnSmtpMail mail = newMail();
        mail.addReplyTo("reply@example.com");

        Email email = build(mail, "default@example.com");

        assertEquals("reply@example.com", email.getReplyToRecipient().getAddress());
        String eml = EmailConverter.emailToEML(email);
        assertTrue(eml.contains("Reply-To: reply@example.com"));
        assertFalse("命令 @reply-to 优先于配置默认值",
                    email.getReplyToRecipient().getAddress().equals("default@example.com"));
    }

    @Test
    public void buildEmailFallsBackToSmtpReplyTo() {
        WnSmtpMail mail = newMail();

        Email email = build(mail, "default@example.com");

        assertEquals("default@example.com", email.getReplyToRecipient().getAddress());
        String eml = EmailConverter.emailToEML(email);
        assertTrue(eml.contains("Reply-To: default@example.com"));
    }

    @Test
    public void buildEmailSupportsDisplayName() {
        WnSmtpMail mail = newMail();
        mail.addReplyTo("reply@example.com=客服");

        Email email = build(mail, null);

        assertEquals("reply@example.com", email.getReplyToRecipient().getAddress());
        assertEquals("客服", email.getReplyToRecipient().getName());
        String eml = EmailConverter.emailToEML(email);
        assertTrue(eml.contains("Reply-To:"));
        assertTrue(eml.contains("<reply@example.com>"));
    }

    @Test
    public void buildEmailSupportsMultipleReplyToAddresses() {
        WnSmtpMail mail = newMail();
        mail.addReplyTo("reply1@example.com", "reply2@example.com=客服");

        Email email = build(mail, null);

        // 多地址直接写 Reply-To 头
        assertNull(email.getReplyToRecipient());
        assertNotNull(email.getHeaders().get("Reply-To"));
        assertEquals(1, email.getHeaders().get("Reply-To").size());
        String eml = EmailConverter.emailToEML(email);
        assertTrue(eml.contains("Reply-To:"));
        assertTrue(eml.contains("reply1@example.com"));
        assertTrue(eml.contains("reply2@example.com"));
    }

    @Test
    public void buildEmailWithoutReplyToHasNoHeader() {
        WnSmtpMail mail = newMail();

        Email email = build(mail, null);

        assertNull(email.getReplyToRecipient());
        String eml = EmailConverter.emailToEML(email);
        assertFalse(eml.contains("Reply-To:"));
    }

    private WnSmtpMail newMail() {
        WnSmtpMail mail = new WnSmtpMail();
        mail.addTo("to@example.com");
        mail.setSubject("hi");
        mail.setContent("hello");
        return mail;
    }

    private MailxSmtpConfig newSmtp(String replyTo) {
        MailxSmtpConfig smtp = new MailxSmtpConfig();
        smtp.setHost("localhost");
        smtp.setPort(25);
        smtp.setAccount("sender@example.com");
        smtp.setPassword("secret");
        smtp.setReplyTo(replyTo);
        return smtp;
    }

    private Email build(WnSmtpMail mail, String smtpReplyTo) {
        MailxSmtpConfig smtp = newSmtp(smtpReplyTo);
        WnMailPosting posting = new WnMailPosting((WnIo) null, new NutMap());
        return posting.buildEmail(smtp, mail);
    }

}
