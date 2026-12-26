package com.site0.walnut.ext.sys.wnode.bean;

/**
 * {@code /wnode/v1/ping} 的 data。
 */
public class WNodePingInfo {

    /**
     * 服务器当前时间（UTC，不带 {@code Z}）。
     */
    private String serverTime;

    /**
     * 本机 Walnut 版本信息。
     */
    private WNodeWalnutInfo walnut;

    public WNodePingInfo() {}

    public WNodePingInfo(String serverTime, WNodeWalnutInfo walnut) {
        this.serverTime = serverTime;
        this.walnut = walnut;
    }

    public String getServerTime() {
        return serverTime;
    }

    public void setServerTime(String serverTime) {
        this.serverTime = serverTime;
    }

    public WNodeWalnutInfo getWalnut() {
        return walnut;
    }

    public void setWalnut(WNodeWalnutInfo walnut) {
        this.walnut = walnut;
    }

}
