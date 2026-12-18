package com.site0.walnut.util;

import java.io.Serializable;

import org.nutz.lang.util.PageInfo;
import org.nutz.log.Log;
import org.nutz.log.Logs;

import com.site0.walnut.api.io.WnIo;
import com.site0.walnut.api.io.WnQuery;
import com.site0.walnut.impl.box.WnSystem;

public class WnPager implements PageInfo, Serializable {

    private static final long serialVersionUID = 1L;

    private static final Log log = Logs.get();

    public static int DEFAULT_PAGE_SIZE = 20;

    public static int MAX_FETCH_SIZE = 200;

    private int pageNumber = 1;

    private int pageSize = DEFAULT_PAGE_SIZE;

    private int pageCount;

    private int recordCount;

    public int skip;
    public int limit;
    public boolean countPage;
    public int pgsz;
    public int pn;
    public long sum_count;
    public int sum_page;
    public static int DEAULT_LIMIT = 500;

    public WnPager() {
        this.sum_count = -1;
        this.sum_page = -1;
    }

    public WnPager(int limit, int skip) {
        this();
        this.set(limit, skip);
    }

    public WnPager(ZParams params) {
        this();
        this.skip = params.getInt("skip", 0);
        this.limit = params.getInt("limit", DEAULT_LIMIT);
        // boolean breakLimit = params.is("blimit", false);

        // 是否计算分页
        this.countPage = params.is("pager") && this.limit > 0;

        // 最大不能超过一千条
        if (this.limit < 0) {
            this.limit = DEAULT_LIMIT;
        }
        // 查询的上限是 10W 条
        if (this.limit > 100000) {
            this.limit = 100000;
        }
        this.pgsz = limit > 0 ? limit : DEAULT_LIMIT;
        this.pn = skip > 0 ? skip / pgsz + 1 : 1;
    }

    public WnPager set(int limit, int skip) {
        this.countPage = true;
        this.skip = skip;
        this.limit = limit;
        this.pgsz = limit > 0 ? limit : DEAULT_LIMIT;
        this.pn = skip > 0 ? skip / pgsz + 1 : 1;
        return this;
    }

    public void setupQuery(WnSystem sys, WnQuery q) {
        setupQuery(sys.io, q);
    }

    public void setupQuery(WnIo io, WnQuery q) {
        // 看看是否需要查询分页信息
        if (this.countPage && this.limit > 0) {
            // this.sum_count = (int) io.count(q);
            // this.sum_page = (int) Math.ceil(((double) this.sum_count) /
            // ((double) this.limit));
            WnQuery q2 = q.clone(); // 为了防止 Io 篡改 query 的内容...
            long sum = io.count(q2);
            this.setSumCount(sum);
        }

        if (this.skip > 0)
            q.skip(this.skip);

        if (this.limit > 0)
            q.limit(this.limit);
    }

    public void setSumCount(long sc) {
        this.sum_count = sc;
        if (this.countPage && this.limit > 0) {
            this.sum_page = (int) Math.ceil(((double) this.sum_count) / ((double) this.limit));
            this.setRecordCount((int) sc);
        }
    }

    public WnPagerObj toPagerObj(int count) {
        WnPagerObj wpo = new WnPagerObj(DEAULT_LIMIT, 5000);
        wpo.set(limit, skip);
        wpo.setTotal(sum_count);
        wpo.setCount(count);
        return wpo;
    }

    @Override
    public WnPager clone() {
        WnPager wp = new WnPager();
        wp.skip = this.skip;
        wp.limit = this.limit;
        wp.countPage = this.countPage;
        wp.pgsz = this.pgsz;
        wp.pn = this.pn;
        wp.sum_count = this.sum_count;
        wp.sum_page = this.sum_page;
        wp.setRecordCount((int) this.sum_count);
        return wp;
    }

    public int getOffset() {
        return skip;
    }

    public int getPageSize() {
        return limit;
    }

    public WnPager resetPageCount() {
        pageCount = -1;
        return this;
    }

    @Override
    public int getPageCount() {
        if (pageCount < 0) {
            pageCount = (int) Math.ceil((double) recordCount / pageSize);
        }
        return pageCount;
    }

    @Override
    public int getPageNumber() {
        return pageNumber;
    }

    @Override
    public int getRecordCount() {
        return recordCount;
    }

    @Override
    public WnPager setPageNumber(int pn) {
        if (1 > pn && log.isInfoEnabled()) {
            log.infof("PageNumber shall start at 1, but input is %d, that mean pager is disable", pn);
        }
        pageNumber = pn;
        return this;
    }

    @Override
    public WnPager setPageSize(int pageSize) {
        this.pageSize = (pageSize > 0 ? pageSize : DEFAULT_PAGE_SIZE);
        return resetPageCount();
    }

    @Override
    public WnPager setRecordCount(int recordCount) {
        this.recordCount = recordCount > 0 ? recordCount : 0;
        this.pageCount = (int) Math.ceil((double) recordCount / pageSize);
        return this;
    }

    @Override
    public String toString() {
        return String.format("size: %d, total: %d, page: %d/%d",
                             pageSize,
                             recordCount,
                             pageNumber,
                             this.getPageCount());
    }

    @Override
    public boolean isFirst() {
        return pageNumber == 1;
    }

    @Override
    public boolean isLast() {
        if (pageCount == 0) {
            return true;
        }
        return pageNumber == pageCount;
    }

    @Override
    public boolean hasNext() {
        return !isLast();
    }

    @Override
    public boolean hasPrevious() {
        return !isFirst();
    }
}
