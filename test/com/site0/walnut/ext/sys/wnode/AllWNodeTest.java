package com.site0.walnut.ext.sys.wnode;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

import com.site0.walnut.ext.sys.wnode.schema.WNodeMysqlSchemaProviderTest;
import com.site0.walnut.ext.sys.wnode.schema.WNodeSchemaProvidersTest;

/**
 * wnode 命令及其服务的全量测试入口。
 *
 * 本包及子包下的测试都在这里挂一次，上层只引用本 Suite，别直接引子测试。
 */
@RunWith(Suite.class)
@Suite.SuiteClasses({WNodeJsonTest.class,
                     WNodeSchemaJsonTest.class,
                     WNodeServiceTest.class,
                     WNodeServiceBehaviorTest.class,
                     WNodeSchemaProvidersTest.class,
                     WNodeMysqlSchemaProviderTest.class,
                     cmd_wnodeTest.class})
public class AllWNodeTest {}
