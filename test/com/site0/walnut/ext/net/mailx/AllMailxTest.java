package com.site0.walnut.ext.net.mailx;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

import com.site0.walnut.ext.net.mailx.hdl.MailxFsStopTest;
import com.site0.walnut.ext.net.mailx.hdl.MailxImapStopTest;
import com.site0.walnut.ext.net.mailx.hdl.MailxReplyToTest;

@RunWith(Suite.class)
@Suite.SuiteClasses({MailxFsStopTest.class, MailxImapStopTest.class, MailxReplyToTest.class})
public class AllMailxTest {}
