package com.site0.walnut;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;
import com.site0.walnut.ext.data.utf8_bom.cmd_utf8_bomTest;
import com.site0.walnut.ext.data.pebble.cmd_pebbleTest;
import com.site0.walnut.impl.box.JvmBoxTest;
import com.site0.walnut.impl.hook.IoHookTest;

/**
 * 不知道为啥，总是有失败，可能是流没有刷新，但是我又没找到哪里没刷新，靠烦恼啊！！！
 * 
 * @author zozoh(zozohtnt@gmail.com)
 */
@RunWith(Suite.class)
@Suite.SuiteClasses({JvmBoxTest.class,
                     IoHookTest.class,
                     cmd_pebbleTest.class,
                     cmd_utf8_bomTest.class})
public class AllWnInBoxTest {}
