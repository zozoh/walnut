package com.site0.walnut.ext.sys.wnode.bean;

/**
 * 契约里的 {@code walnut} 对象：本机 Walnut 版本信息。
 */
public class WNodeWalnutInfo {

    /**
     * 版本号，如 {@code 16.26}。
     */
    private String version;

    /**
     * 版本代号，如 {@code DEV}。
     */
    private String alias;

    public WNodeWalnutInfo() {}

    public WNodeWalnutInfo(String version, String alias) {
        this.version = version;
        this.alias = alias;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getAlias() {
        return alias;
    }

    public void setAlias(String alias) {
        this.alias = alias;
    }

}
