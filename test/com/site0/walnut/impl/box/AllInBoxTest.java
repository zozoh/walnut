package com.site0.walnut.impl.box;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

import com.site0.walnut.impl.box.cmd.JscEmptyScriptTest;
import com.site0.walnut.impl.box.cmd.WnServiceCommandSmokeTest;

@RunWith(Suite.class)
@Suite.SuiteClasses({LinuxTerminalTest.class,
                     JvmCmdTest.class,
                     JvmBoxTest.class,
                     JvmAtomInterruptTest.class,
                     JvmAtomErrorLogTest.class,
                     JscEmptyScriptTest.class,
                     WnServiceCommandSmokeTest.class})
public class AllInBoxTest {}
