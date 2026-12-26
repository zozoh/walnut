package com.site0.walnut.ext.sys.wnode.bean;

import org.nutz.json.JsonField;

/**
 * 一个域的初始化留痕：{@code /wnode/v1/init} 的 data 项，也用于读取
 * {@code ~/.domain/domain.version.json}。
 */
public class WNodeInitInfo {

    private String name;

    private String version;

    @JsonField("layout-fingerprint")
    private String layoutFingerprint;

    @JsonField("init-at")
    private String initAt;

    public WNodeInitInfo() {}

    public WNodeInitInfo(String name,
                         String version,
                         String layoutFingerprint,
                         String initAt) {
        this.name = name;
        this.version = version;
        this.layoutFingerprint = layoutFingerprint;
        this.initAt = initAt;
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

}
