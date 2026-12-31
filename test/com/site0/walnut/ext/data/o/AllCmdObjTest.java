package com.site0.walnut.ext.data.o;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

import com.site0.walnut.ext.data.o.hdl.o_createTest;
import com.site0.walnut.ext.data.o.hdl.o_removeTest;
import com.site0.walnut.ext.data.o.util.WnPopsTest;

/**
 * `o` 命令（命令名 cmd_o，旧称 cmd_obj）全量测试入口。
 *
 * 本包及子包下的测试都在这里挂一次，上层只引用本 Suite，别直接引子测试。
 */
@RunWith(Suite.class)
@Suite.SuiteClasses({WnPopsTest.class,
                     cmd_oTest.class,
                     o_createTest.class,
                     o_removeTest.class})
public class AllCmdObjTest {}
