package com.site0.walnut.ext.data;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

import com.site0.walnut.ext.data.archive.util.MimeSpyTest;
import com.site0.walnut.ext.data.fake.AllFakeTest;
import com.site0.walnut.ext.data.o.AllCmdObjTest;
import com.site0.walnut.ext.data.pebble.cmd_pebbleTest;
import com.site0.walnut.ext.data.sqlx.AllSqlxTest;
import com.site0.walnut.ext.data.tmpl.hdl.TmplLoadEmptyTest;
import com.site0.walnut.ext.data.utf8_bom.cmd_utf8_bomTest;

@RunWith(Suite.class)
@Suite.SuiteClasses({MimeSpyTest.class,
                     AllFakeTest.class,
                     TmplLoadEmptyTest.class,
                     AllSqlxTest.class,
                     AllCmdObjTest.class,
                     cmd_pebbleTest.class,
                     cmd_utf8_bomTest.class,
                     })
public class AllExtDataTest {}
