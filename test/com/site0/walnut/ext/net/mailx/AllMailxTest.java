package com.site0.walnut.ext.net.mailx;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

import com.site0.walnut.ext.net.mailx.hdl.MailxFsStopTest;
import com.site0.walnut.ext.net.mailx.hdl.MailxImapStopTest;

@RunWith(Suite.class)
@Suite.SuiteClasses({MailxFsStopTest.class, MailxImapStopTest.class})
public class AllMailxTest {}
