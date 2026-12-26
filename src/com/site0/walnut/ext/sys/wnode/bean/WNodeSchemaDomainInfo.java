package com.site0.walnut.ext.sys.wnode.bean;

import java.util.List;

/**
 * {@code /wnode/v1/schema} 的 {@code data.domains[]} 项。
 */
public class WNodeSchemaDomainInfo {

    private String name;

    private List<WNodeSchemaDaoInfo> daos;

    public WNodeSchemaDomainInfo() {}

    public WNodeSchemaDomainInfo(String name, List<WNodeSchemaDaoInfo> daos) {
        this.name = name;
        this.daos = daos;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<WNodeSchemaDaoInfo> getDaos() {
        return daos;
    }

    public void setDaos(List<WNodeSchemaDaoInfo> daos) {
        this.daos = daos;
    }

}
