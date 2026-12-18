package com.site0.walnut.ext.sys.sql;

import org.nutz.lang.util.NutBean;

import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnObj;
import com.site0.walnut.impl.box.WnSystem;
import com.site0.walnut.util.Wn;
import com.site0.walnut.util.Wlang;
import com.site0.walnut.util.Ws;

public class WnDaoAuth {

    private String url;

    private String username;

    private String password;

    private int maxActive;

    private int maxWait;

    private boolean testWhileIdle;

    private String history;

    public WnDaoAuth() {
        this.maxActive = 50;
        this.maxWait = 15000;
        this.testWhileIdle = true;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public boolean hasPassword() {
        return !Ws.isBlank(password);
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public int getMaxActive() {
        return maxActive;
    }

    public void setMaxActive(int maxActive) {
        this.maxActive = maxActive;
    }

    public int getMaxWait() {
        return maxWait;
    }

    public void setMaxWait(int maxWait) {
        this.maxWait = maxWait;
    }

    public boolean isTestWhileIdle() {
        return testWhileIdle;
    }

    public void setTestWhileIdle(boolean testWhileIdle) {
        this.testWhileIdle = testWhileIdle;
    }

    public boolean hasHistory() {
        return !Ws.isBlank(history);
    }

    public String getHistory() {
        return history;
    }

    public void setHistory(String history) {
        this.history = history;
    }

    @Override
    public boolean equals(Object input) {
        if (this == input) {
            return true;
        }
        if (null == input) {
            return false;
        }
        if (input instanceof WnDaoAuth) {
            return ((WnDaoAuth) input).toKey().equals(this.toKey());
        }
        return false;
    }

    public String toKey() {
        return String.format("%s%s:%s@[%s](%d/%d)",
                             testWhileIdle ? "=" : ":",
                             username,
                             Wlang.md5(password),
                             url,
                             maxActive,
                             maxWait);
    }

    public String toString() {
        String s = this.toKey();
        if (this.hasPassword()) {
            s += "***";
        }
        return s;
    }

    public static WnDaoAuth loadAuth(WnIo io, String daoName, NutBean vars) {
        String ph = "~/.dao/" + daoName + ".dao.json";
        String aph = Wn.normalizeFullPath(ph, vars);
        WnObj oDao = io.check(null, aph);
        return io.readJson(oDao, WnDaoAuth.class);
    }

    public static WnDaoAuth loadAuth(WnSystem sys, String daoName) {
        return loadAuth(sys.io, daoName, sys.session.getEnv());
    }

}
