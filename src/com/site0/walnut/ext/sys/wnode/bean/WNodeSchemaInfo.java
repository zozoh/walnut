package com.site0.walnut.ext.sys.wnode.bean;

import java.util.List;

/**
 * {@code /wnode/v1/schema} 的 data。
 */
public class WNodeSchemaInfo {

    /**
     * 响应协议，固定 {@code WN-NODE-SCHEMA/1}。
     */
    private String protocol;

    private String serverTime;

    private List<WNodeSchemaDomainInfo> domains;

    public WNodeSchemaInfo() {}

    public WNodeSchemaInfo(String protocol,
                           String serverTime,
                           List<WNodeSchemaDomainInfo> domains) {
        this.protocol = protocol;
        this.serverTime = serverTime;
        this.domains = domains;
    }

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }

    public String getServerTime() {
        return serverTime;
    }

    public void setServerTime(String serverTime) {
        this.serverTime = serverTime;
    }

    public List<WNodeSchemaDomainInfo> getDomains() {
        return domains;
    }

    public void setDomains(List<WNodeSchemaDomainInfo> domains) {
        this.domains = domains;
    }

}
