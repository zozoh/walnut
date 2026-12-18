package com.site0.walnut.ext.sys.sql;

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

import javax.sql.DataSource;

import com.alibaba.druid.pool.DruidDataSource;
import com.site0.walnut.log.WnLog;
import com.site0.walnut.util.Wlog;

public class WnDataSource implements DataSource {

    private static final WnLog log = Wlog.getCMD();

    private static Map<String, DataSource> dataSources = new HashMap<>();

    public static DataSource getDataSource(WnDaoAuth info) {
        String key = info.toKey();
        DataSource ds = dataSources.get(key);
        if (null == ds) {
            synchronized (WnDataSource.class) {
                ds = __get_or_create_datasource(info, key);
            }
        }
        return ds;
    }

    public static DataSource __get_or_create_datasource(WnDaoAuth info, String key) {
        DataSource ds = dataSources.get(key);
        if (null == ds) {
            if (log.isDebugEnabled()) {
                log.debugf("setup datasource: %s", key);
            }
            DruidDataSource dataSource = new DruidDataSource();
            dataSource.setUrl(info.getUrl());
            dataSource.setUsername(info.getUsername());
            dataSource.setPassword(info.getPassword());
            dataSource.setMaxActive(info.getMaxActive());
            dataSource.setMaxWait(info.getMaxWait());
            dataSource.setTestWhileIdle(info.isTestWhileIdle());
            ds = new WnDataSource(dataSource);
            dataSources.put(key, ds);
        }
        return ds;
    }

    private DataSource ds;

    public WnDataSource(DataSource ds) {
        this.ds = ds;
    }

    private Connection wrap(Connection conn) {
        return new WnConnection(conn);
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        return ds.unwrap(iface);
    }

    public boolean isWrapperFor(Class<?> iface) throws SQLException {
        return ds.isWrapperFor(iface);
    }

    public Connection getConnection() throws SQLException {
        return wrap(ds.getConnection());
    }

    public Connection getConnection(String username, String password) throws SQLException {
        return wrap(ds.getConnection(username, password));
    }

    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return ds.getParentLogger();
    }

    public PrintWriter getLogWriter() throws SQLException {
        return ds.getLogWriter();
    }

    public void setLogWriter(PrintWriter out) throws SQLException {
        ds.setLogWriter(out);
    }

    public void setLoginTimeout(int seconds) throws SQLException {
        ds.setLoginTimeout(seconds);
    }

    public int getLoginTimeout() throws SQLException {
        return ds.getLoginTimeout();
    }

}
