package com.lecturesignplatform.common.result;

import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 分页返回结构。全项目分页接口统一返回 {@code Result<PageVO<T>>}。
 *
 * <p>入参约定：{@code page} 从 1 开始，{@code pageSize} 默认 10、上限 100。
 * 上限校验在 {@code PageQuery} 里做，避免有人传 pageSize=999999 拖垮数据库。</p>
 *
 * @param <T> 列表元素类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageVO<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 当前页数据 */
    private List<T> records;

    /** 总记录数 */
    private long total;

    /** 当前页码，从 1 开始 */
    private long page;

    /** 每页条数 */
    private long pageSize;

    public static <T> PageVO<T> empty(long page, long pageSize) {
        return new PageVO<>(new ArrayList<>(), 0L, page, pageSize);
    }

    /** 直接由 MyBatis-Plus 的分页对象转换 */
    public static <T> PageVO<T> of(IPage<T> page) {
        return new PageVO<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    /** 分页对象转换时顺带把 Entity 映射成 VO，避免每个 Service 都写一遍循环 */
    public static <E, V> PageVO<V> of(IPage<E> page, Function<E, V> converter) {
        List<V> list = page.getRecords().stream().map(converter).toList();
        return new PageVO<>(list, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * 手工组装分页结构。
     *
     * <p>适用场景：一次查询拿到主表记录后，还要再批量查关联数据（比如报名单要带讲座标题、
     * 候补人数），没法直接用 {@link #of(IPage, Function)} 一步映射完，只能先转 VO 再包装。
     * 这时总记录数仍取原 {@code IPage} 的 {@code total}，别用 {@code list.size()}——
     * 那是当前页条数，不是总数。</p>
     */
    public static <T> PageVO<T> of(List<T> records, long total, long page, long pageSize) {
        return new PageVO<>(records == null ? new ArrayList<>() : records, total, page, pageSize);
    }
}
