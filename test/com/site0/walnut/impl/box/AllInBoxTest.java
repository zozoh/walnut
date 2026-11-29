package com.site0.walnut.impl.box;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

import com.site0.walnut.impl.box.cmd.JscEmptyScriptTest;

@RunWith(Suite.class)
@Suite.SuiteClasses({LinuxTerminalTest.class, JvmCmdTest.class, JvmAtomInterruptTest.class,
                     JscEmptyScriptTest.class})
public class AllInBoxTest {}
