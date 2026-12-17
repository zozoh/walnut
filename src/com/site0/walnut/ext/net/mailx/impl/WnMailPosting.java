package com.site0.walnut.ext.net.mailx.impl;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.site0.walnut.util.Wfiles;
import org.nutz.lang.Streams;
import org.nutz.lang.util.NutBean;
import org.nutz.web.WebException;
import com.site0.walnut.api.err.Er;
import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.ext.net.mailx.bean.MailxSmtpConfig;
import com.site0.walnut.ext.net.mailx.bean.WnMailAttachment;
import com.site0.walnut.ext.net.mailx.bean.WnSmtpMail;
import com.site0.walnut.ext.net.mailx.util.Mailx;
import com.site0.walnut.ext.net.mailx.bean.WnMailSecurity;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.Ws;

import org.simplejavamail.api.email.Email;
import org.simplejavamail.api.email.EmailPopulatingBuilder;
import org.simplejavamail.api.mailer.Mailer;
import org.simplejavamail.api.mailer.config.Pkcs12Config;
import org.simplejavamail.email.EmailBuilder;
import org.simplejavamail.mailer.MailerBuilder;

import jakarta.mail.Address;
import jakarta.mail.internet.InternetAddress;

public class WnMailPosting {

    // private static final Log log = Wlog.getCMD();

    private WnIo io;

    private NutBean vars;

    public WnMailPosting(WnSystem sys) {
        this(sys.io, sys.session.getEnv());

    }

    public WnMailPosting(WnIo io, NutBean sessionVars) {
        this.io = io;
        this.vars = sessionVars;
    }

    public WebException send(MailxSmtpConfig smtp, WnSmtpMail mail) {
        Email mo = this.buildEmail(smtp, mail);

        //
        // 搞定，发送
        //
        Mailer mailer = MailerBuilder
            .withSMTPServer(smtp.getHost(),
                            smtp.getPort(),
                            smtp.getAccount(),
                            smtp.getPassword())
            .withTransportStrategy(smtp.getStrategy())
            .buildMailer();
        CompletableFuture<Void> re = mailer.sendMail(mo);

        // 同步等待发送结果
        try {
            re.get();
            return null; // 没有错误
        }
        catch (Exception e) {
            return Er.wrap(e);
        }
    }

    /**
     * 根据 SMTP 配置和邮件上下文构造 simple-java-mail 的 Email 对象。
     * 不真正发信，便于单测校验邮件头。
     */
    public Email buildEmail(MailxSmtpConfig smtp, WnSmtpMail mail) {
        // 小防守一把
        if (!smtp.hasAccount()) {
            throw Er.create("e.mailx.smtp.WithoutAccount");
        }

        // 添加固定收件人
        if (smtp.hasMailTo()) {
            mail.addTo(smtp.getMailTo());
        }
        if (smtp.hasMailCc()) {
            mail.addCc(smtp.getMailCc());
        }
        if (smtp.hasMailBcc()) {
            mail.addBcc(smtp.getMailBcc());
        }
        // 命令 @reply-to 优先；未提供时使用通道配置 smtp.replyTo
        if (!mail.hasReplyTo() && smtp.hasReplyTo()) {
            mail.setReplyTo(smtp.getReplyTo());
        }

        // 检查一下
        if (!mail.hasTo()) {
            throw Er.create("e.mailx.smtp.WithoutToAddress");
        }
        //
        // 准备构造邮件
        EmailPopulatingBuilder builder;

        //
        // 设置发件人
        //
        if (smtp.hasAlias()) {
            builder = EmailBuilder.startingBlank()
                .from(smtp.getAlias(), smtp.getMailFrom());
        } else {
            builder = EmailBuilder.startingBlank().from(smtp.getMailFrom());
        }

        // to/cc/bcc
        if (mail.hasTo()) {
            builder.to(mail.getTo().trim());
        }
        if (mail.hasCc()) {
            builder.cc(mail.getCc().trim());
        }
        if (mail.hasBcc()) {
            builder.bcc(mail.getBcc().trim());
        }
        // reply-to
        if (mail.hasReplyTo()) {
            this.applyReplyTo(builder, mail.getReplyTo());
        }

        // subject
        builder.withSubject(mail.getSubject());

        // content
        if (mail.hasContent()) {
            if (mail.isAsHtml()) {
                builder.withHTMLText(mail.getContent());
            } else {
                builder.withPlainText(mail.getContent());
            }
        }

        // attachment
        if (mail.hasAttachments()) {
            List<String> atPaths = mail.getAttachmentPaths();

            // 根据路径读取
            if (null != atPaths) {
                for (String atPath : atPaths) {
                    String aph = Wn.normalizeFullPath(atPath, vars);
                    WnObj ato = io.check(null, aph);
                    String name = ato.name();
                    String suffix = Wfiles.getSuffix(name);
                    // 如果设置了 title 采用 title 作为名称
                    String title = ato.getString("title");
                    if (!Ws.isBlank(title)) {
                        if (!title.endsWith(suffix)) {
                            title += suffix;
                        }
                        name = title;
                    }
                    String mime = ato.mime();
                    byte[] bs = io.readBytes(ato);
                    builder.withAttachment(name, bs, mime);
                }
            }

            // 设置的固定
            List<WnMailAttachment> ats = mail.getAttachment();
            if (null != ats) {
                for (WnMailAttachment at : ats) {
                    String name = at.getName();
                    String mime = at.getMime();
                    byte[] bs = at.getContent();
                    builder.withAttachment(name, bs, mime);
                }
            }
        }

        // 固定 attachment
        if (mail.hasAttachments()) {

        }

        // security
        if (mail.hasSecurity()) {
            WnMailSecurity secu = mail.getSecurity();
            // if (log.isInfoEnabled()) {
            // log.infof("mail.security=%s", secu.toString());
            // }
            // SMIMI
            if (secu.isSMIME()) {
                // 签名设置
                if (secu.hasSign()) {
                    Pkcs12Config pkcs12 = Mailx
                        .createPkcs12Config(io, vars, secu);
                    builder.signWithSmime(pkcs12);
                }

                // 证书路径
                if (secu.hasEncryptCertFile()) {
                    String ecf = secu.getEncryptCertFile();
                    WnObj oCert = Wn.checkObj(io, vars, ecf);
                    InputStream ins = io.getInputStream(oCert, 0);
                    try {
                        builder.encryptWithSmime(ins);
                    }
                    finally {
                        Streams.safeClose(ins);
                    }
                }
            }
            // 报警吧
            else {
                throw Er.create("e.mailx.security.UnknownType", secu.getType());
            }
        }

        return builder.buildEmail();
    }

    private void applyReplyTo(EmailPopulatingBuilder builder, String replyTo) {
        List<InternetAddress> addrs = this.parseReplyTo(replyTo);
        if (addrs.isEmpty()) {
            return;
        }

        // simple-java-mail 7.5.2 只支持单个 Reply-To 收件人
        if (addrs.size() == 1) {
            InternetAddress addr = addrs.get(0);
            String name = addr.getPersonal();
            if (Ws.isBlank(name)) {
                builder.withReplyTo(addr.getAddress());
            } else {
                builder.withReplyTo(name, addr.getAddress());
            }
            return;
        }

        // 多个 Reply-To 地址直接写入 Reply-To 头
        Address[] arr = addrs.toArray(new Address[addrs.size()]);
        builder.withHeader("Reply-To", InternetAddress.toString(arr));
    }

    private List<InternetAddress> parseReplyTo(String replyTo) {
        List<InternetAddress> list = new ArrayList<>();
        if (Ws.isBlank(replyTo)) {
            return list;
        }
        for (String token : this.splitAddressList(replyTo)) {
            InternetAddress addr = this.parseOneAddress(token);
            if (null != addr) {
                list.add(addr);
            }
        }
        return list;
    }

    private List<String> splitAddressList(String raw) {
        List<String> list = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        int angle = 0;
        char quote = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (quote != 0) {
                sb.append(c);
                if (c == '\\' && i + 1 < raw.length()) {
                    sb.append(raw.charAt(++i));
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"') {
                quote = c;
                sb.append(c);
                continue;
            }
            if (c == '<') {
                angle++;
            } else if (c == '>' && angle > 0) {
                angle--;
            }
            if ((c == ';' || c == ',') && angle == 0) {
                this.addAddressToken(list, sb.toString());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        this.addAddressToken(list, sb.toString());
        return list;
    }

    private void addAddressToken(List<String> list, String token) {
        String s = token.trim();
        if (!Ws.isBlank(s)) {
            list.add(s);
        }
    }

    private InternetAddress parseOneAddress(String token) {
        String s = token.trim();
        if (Ws.isBlank(s)) {
            return null;
        }
        try {
            return this.__parseOneAddress(s);
        }
        catch (Exception e) {
            throw Er.wrap(e);
        }
    }

    private InternetAddress __parseOneAddress(String s) throws Exception {
        // 支持 <显示名=地址> / <地址=显示名>，与 WnMimeMail 的地址表示对齐
        if (s.startsWith("<") && s.endsWith(">")) {
            String inner = s.substring(1, s.length() - 1).trim();
            int pos = inner.indexOf('=');
            if (pos > 0) {
                return this.__parseAddrNamePair(inner.substring(0, pos),
                                                inner.substring(pos + 1));
            }
            s = inner;
        }
        // 支持地址=显示名，譬如 reply@example.com=客服
        else {
            int pos = s.indexOf('=');
            if (pos > 0 && pos < s.length() - 1 && s.indexOf('=', pos + 1) < 0) {
                String left = s.substring(0, pos).trim();
                String right = s.substring(pos + 1).trim();
                if (left.indexOf('@') > 0 && right.indexOf('@') < 0) {
                    return new InternetAddress(left, right, "UTF-8");
                }
            }
        }
        // 标准 RFC 地址，譬如 显示名 <reply@example.com>
        InternetAddress[] arr = InternetAddress.parse(s, false);
        if (null == arr || arr.length == 0) {
            return null;
        }
        return arr[0];
    }

    private InternetAddress __parseAddrNamePair(String left, String right) throws Exception {
        left = left.trim();
        right = right.trim();
        boolean leftIsMail = left.indexOf('@') > 0;
        boolean rightIsMail = right.indexOf('@') > 0;
        // 优先按 显示名=邮箱 解释；若只有左边像邮箱，则为 邮箱=显示名
        if (leftIsMail && !rightIsMail) {
            return new InternetAddress(left, right, "UTF-8");
        }
        if (rightIsMail) {
            return new InternetAddress(right, left, "UTF-8");
        }
        return new InternetAddress(left, false);
    }

}
