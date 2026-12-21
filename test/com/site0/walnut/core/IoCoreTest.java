package com.site0.walnut.core;

import org.junit.After;

import com.site0.walnut.api.io.MimeMap;
import com.site0.walnut.util.Wn;

public abstract class IoCoreTest {

    protected IoCoreSetup setup;

    public IoCoreTest() {
        setup = new IoCoreSetup();
    }

    protected MimeMap mimes() {
        return this.setup.getMimes();
    }

    @After
    public void cleanupIoCoreSetup() {
        try {
            if (null != setup) {
                setup.close();
            }
        }
        finally {
            Wn.Ctx.clear();
        }
    }

}
