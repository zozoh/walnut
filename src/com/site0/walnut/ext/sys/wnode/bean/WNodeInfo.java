package com.site0.walnut.ext.sys.wnode.bean;

import java.util.List;

import org.nutz.json.JsonField;
import org.nutz.lang.util.NutMap;
import org.nutz.web.ajax.AjaxReturn;

/**
 * {@code /wnode/v1/info} 的 data。
 */
public class WNodeInfo {

    /**
     * 响应协议，固定 {@code WN-NODE-INFO/1}。
     */
    private String protocol;

    private String serverTime;

    private WNodeWalnutInfo walnut;

    private String name;

    private String version;

    @JsonField("layout-fingerprint")
    private String layoutFingerprint;

    @JsonField("init-at")
    private String initAt;

    /**
     * 域主用户元数据，来自 {@code WnUser.toBean(WnRoleLoader)}。
     */
    private NutMap owner;

    private List<WNodeDaoInfo> daos;

    /**
     * {@code ~/jsbin/check-domain.js} 的结果（AjaxReturn）；没有或失败时为 {@code null}。
     */
    @JsonField("check-domain")
    private AjaxReturn checkDomain;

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

    public WNodeWalnutInfo getWalnut() {
        return walnut;
    }

    public void setWalnut(WNodeWalnutInfo walnut) {
        this.walnut = walnut;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getLayoutFingerprint() {
        return layoutFingerprint;
    }

    public void setLayoutFingerprint(String layoutFingerprint) {
        this.layoutFingerprint = layoutFingerprint;
    }

    public String getInitAt() {
        return initAt;
    }

    public void setInitAt(String initAt) {
        this.initAt = initAt;
    }

    public NutMap getOwner() {
        return owner;
    }

    public void setOwner(NutMap owner) {
        this.owner = owner;
    }

    public List<WNodeDaoInfo> getDaos() {
        return daos;
    }

    public void setDaos(List<WNodeDaoInfo> daos) {
        this.daos = daos;
    }

    public AjaxReturn getCheckDomain() {
        return checkDomain;
    }

    public void setCheckDomain(AjaxReturn checkDomain) {
        this.checkDomain = checkDomain;
    }

}
