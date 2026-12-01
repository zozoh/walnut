package com.site0.walnut.web2.bgt;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

/**
 * BGT (background task) package test suite.
 */
@RunWith(Suite.class)
@Suite.SuiteClasses({WnBgTaskThreadWaitTest.class,
                     WnBgTaskThreadErrorsTest.class,
                     WnExpiObjTableCleanerTest.class,
                     WnBgThreadTest.class,
                     WnBgTaskThreadShutdownTest.class,
                     WnWebBootDestroyTest.class})
public class AllBgtTest {}
