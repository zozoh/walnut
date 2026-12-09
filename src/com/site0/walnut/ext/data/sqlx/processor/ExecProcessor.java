package com.site0.walnut.ext.data.sqlx.processor;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

import org.nutz.json.Json;
import com.site0.walnut.util.Wnum;
import com.site0.walnut.log.WnLog;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.data.sqlx.util.Sqlx;
import com.site0.walnut.util.Wlog;

public class ExecProcessor implements SqlProcessor<SqlExecResult> {

    private WnLog log;

    public ExecProcessor(WnLog log) {
        this.log = log;
    }

    @Override
    public SqlExecResult run(Connection conn, String sql) {
        if (log.isInfoEnabled()) {
            log.info(Wlog.msg(sql));
        }
        // 准备返回
        SqlExecResult re = new SqlExecResult();

        try {
            // 准备语句
            Statement sta = conn.createStatement();

            // 执行
            sta.execute(sql);
            re.updateCount = sta.getUpdateCount();
        }
        catch (Exception e) {
            if (log.isWarnEnabled()) {
                log.warnf("SQL Fail: %s", sql);
            }
            throw Er.create(e, "e.cmd.sqlx.exec.Failed", e.toString());
        }

        return re;
    }

    @Override
    public SqlExecResult runWithParams(Connection conn,
                                       String sql,
                                       Object[] params) {
        if (log.isInfoEnabled()) {
            log.info(Wlog.msg(sql));
            log.info(Wlog.msg("Params: " + Json.toJson(params)));
        }
        // 准备返回
        SqlExecResult re = new SqlExecResult();

        try {
            // 准备语句
            PreparedStatement sta = conn.prepareStatement(sql);
            Sqlx.setParmas(sta, params);

            // 执行
            sta.execute();
            re.updateCount = sta.getUpdateCount();
        }
        catch (Exception e) {
            if (log.isWarnEnabled()) {
                log.warnf("SQL Fail: %s", sql);
            }
            throw Er.create(e, "e.cmd.sqlx.exec.Failed", e.toString());
        }

        return re;
    }

    @Override
    public SqlExecResult batchRun(Connection conn,
                                  String sql,
                                  List<Object[]> paramList) {
        if (log.isInfoEnabled()) {
            log.info(Wlog.msg(sql));
            int N = paramList.size();
            if (paramList.isEmpty()) {
                log.info(Wlog.msg("Params: []"));
            } else {
                log.info(Wlog.msgf("Params x%d:", N));
                int M = Math.min(3, N);
                for (int i = 0; i < M; i++) {
                    Object[] params = paramList.get(i);
                    log.info(Wlog.msgf(" %d) %s ", i, Json.toJson(params)));
                }
            }

        }
        // 准备返回
        SqlExecResult re = new SqlExecResult();

        if (null == paramList || paramList.isEmpty()) {
            return re;
        }

        try {
            // 准备语句
            PreparedStatement sta = conn.prepareStatement(sql);

            // sta.executeBatch();
            for (Object[] params : paramList) {
                Sqlx.setParmas(sta, params);
                sta.addBatch();
            }

            // 执行
            int[] batchResult = sta.executeBatch();
            // updateCount 表示本批各语句影响行数之和；批量后 sta.getUpdateCount() 不可靠
            re.updateCount = Wnum.sum(batchResult);
            // batchTotal 保留原语义（各语句影响行数之和），兼容已有调用方
            re.batchTotal = Wnum.sum(batchResult);

        }
        catch (Exception e) {
            if (log.isWarnEnabled()) {
                log.warnf("SQL Fail: %s", sql);
            }
            throw Er.create(e, "e.cmd.sqlx.exec.Failed", e.toString());
        }

        return re;
    }

}
