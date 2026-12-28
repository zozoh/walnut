package com.site0.walnut.ext.sys;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;
import com.site0.walnut.ext.sys.schedule.WnCronSlotTest;
import com.site0.walnut.ext.sys.wnode.AllWNodeTest;

@RunWith(Suite.class)
@Suite.SuiteClasses({WnCronSlotTest.class,
                     AllWNodeTest.class})
public class AllSysTest {}
