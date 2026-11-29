package com.site0.walnut.ext.net.mailx.impl;

import static com.site0.walnut.ext.net.mailx.util.Mailx.LOG;

import java.io.ByteArrayInputStream;
import java.security.Security;
import java.util.LinkedList;
import java.util.List;
import java.util.Vector;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.nutz.json.Json;
import com.site0.walnut.util.Wfiles;
import org.nutz.lang.util.NutMap;
import com.site0.walnut.log.WnLog;
import org.simplejavamail.api.mailer.config.Pkcs12Config;
import org.simplejavamail.utils.mail.smime.SmimeKey;
import org.simplejavamail.utils.mail.smime.SmimeKeyStore;

import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.api.io.WnRace;
import com.site0.walnut.ext.net.mailx.MailxContext;
import com.site0.walnut.ext.net.mailx.bean.WnMailPart;
import com.site0.walnut.ext.net.mailx.bean.WnMailSecurity;
import com.site0.walnut.ext.net.mailx.bean.WnMimeMail;
import com.site0.walnut.ext.net.mailx.bean.WnMimePkcs12Mail;
import com.site0.walnut.ext.net.mailx.util.Mailx;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.util.Wlog;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.Ws;
import com.site0.walnut.util.tmpl.WnTmplX;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;

public abstract class WnMailRecieving implements Runnable {

    private static final WnLog log = Wlog.getCMD();

    private static final String HR = Ws.repeat('#', 80);

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    public boolean isAutoDecrypt;

    public WnSystem sys;

    public MailxContext fc;

    public boolean showHeader;

    public boolean debug;

    public int i;

    public int N;

    public WnTmplX taTmpl;

    public NutMap fixedMeta;

    public WnTmplX attachmentTmpl;

    public String after;

    public String asContent;

    public Vector<WnObj> outputs;

    public Session session;

    abstract protected Message getMailMessage();

    abstract protected String dump_mail_msg();

    private WnMimeMail mimeMail;

    private WnObj outputMailObj;

    @Override
    public void run() {
        try {
            run_with_error();
        }
        catch (MessagingException e) {
            String str = String
                .format("Error raised MailRecieving: i=%s, N=%s, msg=%s", i, N, dump_mail_msg());
            log.warn(str, e);
        }
    }

    protected void run_with_error() throws MessagingException {
        // 获取邮件消息对象
        Message msg = this.getMailMessage();

        // 解析为标准邮件对象
        this.mimeMail = buildMail(msg);

        // 输出到数据集
        if (null != taTmpl) {
            this.outputMailObj = create_mail_obj(mimeMail);
            // 计入结果
            outputs.add(outputMailObj);
        }
        // 仅仅打印信息
        else {
            LOG(sys,
                debug,
                "%s\n# %d/%d) id=%s; sender=%s; subject=[%s]\n%s\n%s",
                HR,
                i,
                N,
                mimeMail.getMessageId(),
                mimeMail.getSender(),
                mimeMail.getSubject(),
                HR,
                mimeMail.dumpString(showHeader));
        }
    }

    protected WnMimeMail buildMail(Message msg) throws MessagingException {
        WnMimeMail mail = null;

        // 获取邮件内容类型
        String contentType = Mailx.evalContentType(msg.getContentType(), null);

        // 加密邮件尝试解密
        if (isAutoDecrypt && "application/pkcs7-mime".equals(contentType)) {
            try {
                SmimeKey smimeKey = preparePkcs7SmimeKey(fc.mail.getSecurity());
                mail = new WnMimePkcs12Mail(session, smimeKey);
                mail.fromMessage(msg, asContent);
            }
            // 如果解密失败，尝试 fallback
            catch (RuntimeException e) {
                if (fc.mail.hasFallbackSecurity()) {
                    SmimeKey smimeKey = preparePkcs7SmimeKey(fc.mail.getFallbackSecurity());
                    mail = new WnMimePkcs12Mail(session, smimeKey);
                    mail.fromMessage(msg, asContent);
                }
                // 没有的话，就直接抛出就好
                else {
                    throw e;
                }
            }
        }
        // 普通邮件
        else {
            mail = new WnMimeMail(msg, asContent);
        }
        return mail;
    }

    protected SmimeKey preparePkcs7SmimeKey(WnMailSecurity secu) {
        Pkcs12Config pkcs12 = Mailx.createPkcs12Config(sys, secu);
        ByteArrayInputStream storeIns = new ByteArrayInputStream(pkcs12.getPkcs12StoreData());
        char[] storePasswd = pkcs12.getStorePassword();
        SmimeKeyStore keyStore = new SmimeKeyStore(storeIns, storePasswd);
        String keyAlias = secu.getSign().getKeyAlias();
        String keyPasswd = secu.getSign().getKeyPassword();
        SmimeKey smimeKey = keyStore.getPrivateKey(keyAlias, keyPasswd.toCharArray());
        return smimeKey;
    }

    protected WnObj create_mail_obj(WnMimeMail mail) {
        // 不是 JSON 输出，也要打印到控制台
        // LOG(sys, debug, "%d/%d) %s", i, N, mail.toBrief());
        LOG(sys,
            debug,
            "mailx_fs_loop: i=%d/%d; create_mail_obj: asContent=%s, mailBrief=%s",
            i,
            N,
            asContent,
            mail.toBrief());
        NutMap meta = mail.toMeta(showHeader);
        meta.put("tp", "txt");
        meta.put("mime", "text/plain");

        if (null != fixedMeta) {
            meta.putAll(fixedMeta);
        }

        // 寻找正文
        List<WnMailPart> textCans = mail.findContentParts(asContent);
        String text = null;
        if (!textCans.isEmpty()) {
            // 采用最后一个文本
            WnMailPart textPart = textCans.get(textCans.size() - 1);
            String mime = textPart.getContentType();
            LOG(sys,
                debug,
                "mailx_fs_loop: i=%d/%d; create_mail_obj: textPart.mime=%s",
                i,
                N,
                mime);
            if ("text/html".equals(mime)) {
                meta.put("mime", "text/html");
                meta.put("tp", "html");
            } else {
                meta.put("mime", "text/plain");
                meta.put("tp", "txt");
            }

            if (textPart.hasFileName()) {
                meta.put("msg_content_name", textPart.getFileName());
            }
            text = textPart.getContent();
        }
        // 如果木有，就打印一下
        else {
            LOG(sys, debug, "mailx_fs_loop: i=%d/%d; create_mail_obj: textCans is empty", i, N);
            List<WnMailPart> bodyParts = mail.getBodyParts();
            if (null == bodyParts) {
                LOG(sys,
                    debug,
                    "mailx_fs_loop: i=%d/%d; create_mail_obj: because of bodyParts is null",
                    i,
                    N);
            } else if (bodyParts.isEmpty()) {
                LOG(sys,
                    debug,
                    "mailx_fs_loop: i=%d/%d; create_mail_obj: because of bodyParts is empty",
                    i,
                    N);
            } else {
                LOG(sys,
                    debug,
                    "mailx_fs_loop: i=%d/%d; create_mail_obj: because NOT '%s' in bodyParts.len=%d",
                    i,
                    N,
                    asContent,
                    bodyParts.size());
                int x = 0;
                for (WnMailPart mp : bodyParts) {
                    LOG(sys,
                        debug,
                        "mailx_fs_loop: i=%d/%d; create_mail_obj: part[%d], contentType=%s, headers=%s",
                        i,
                        N,
                        x,
                        mp.getContentType(),
                        Json.toJson(mp.getHeaders()));
                    x++;
                }
            }
        }

        // 准备目标路径，并创建对象
        String mailPath = taTmpl.render(meta);
        String mailAbsPath = Wn.normalizeFullPath(mailPath, sys, false);
        String mailParentPath = Wfiles.getParent(mailAbsPath);
        String mailFileName = Wfiles.getName(mailAbsPath);
        WnObj oMailDir = sys.io.createIfNoExists(null, mailParentPath, WnRace.DIR);
        // 邮件元数据较多，重收时删除重建，不复用旧对象
        WnObj oMail = sys.io.createIfExists(oMailDir, mailFileName, WnRace.FILE);

        // 写入对象元数据
        sys.io.appendMeta(oMail, meta);
        LOG(sys, debug, "     Mail-Recieving appendMeta: %s", Json.toJson(meta));
        // 写入正文
        if (null != text) {
            sys.io.writeText(oMail, text);
            LOG(sys, debug, "     Mail-Recieving writeText: len=%s", text.length());
        } else {
            LOG(sys, debug, "     Mail-Recieving writeText: text is null");
        }

        //
        // 计入附件
        //
        if (null != attachmentTmpl) {
            List<WnMailPart> attachments = mail.findAttachmentParts(asContent);
            if (null != attachments) {
                int x = 0;
                int M = attachments.size();
                List<String> attachmentIds = new LinkedList<>();
                LOG(sys, debug, "     it will add attachments: M=%d", M);
                for (WnMailPart att : attachments) {
                    x++;
                    String fnm = att.getFileName();
                    NutMap ctx = new NutMap("attachment_file_name", fnm);
                    ctx.attach(oMail);
                    String atPath = attachmentTmpl.render(ctx);
                    String atAbsPath = Wn.normalizeFullPath(atPath, sys, false);
                    LOG(sys, debug, "     add attachment x=%d, fnm=%s => %s", x, fnm, atAbsPath);
                    String pPath = Wfiles.getParent(atAbsPath);
                    String atName = Wfiles.getName(atAbsPath);
                    WnObj oAtP = sys.io.createIfNoExists(null, pPath, WnRace.DIR);
                    // 附件对象可复用，存在就直接覆盖内容
                    WnObj oAtt = sys.io.createIfNoExists(oAtP, atName, WnRace.FILE);
                    byte[] data = att.getData();
                    sys.io.writeBytes(oAtt, data);
                    attachmentIds.add(oAtt.id());
                }
                if (attachmentIds.size() > 0) {
                    sys.io.appendMeta(oMail, new NutMap("msg_attachments", attachmentIds));
                }
            }
        }

        // 执行回调
        if (!Ws.isBlank(after)) {
            String input = after;
            // 命令来自一个文件
            if (after.startsWith("o:")) {
                String path = after.substring(2).trim();
                WnObj oAfter = Wn.checkObj(sys, path);
                input = sys.io.readText(oAfter);
            }
            // 渲染命令
            if (!Ws.isBlank(input)) {
                String cmdText = WnTmplX.exec(input, oMail);
                sys.exec(cmdText);
            }
        }
        return oMail;
    }

    public WnMimeMail getMimeMail() {
        return mimeMail;
    }

    public WnObj getOutputMailObj() {
        return outputMailObj;
    }

}