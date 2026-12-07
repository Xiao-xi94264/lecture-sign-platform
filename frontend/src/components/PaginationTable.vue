<template>
  <div class="pagination-table">
    <!-- 第三态：错误。列表页必须能区分"加载中 / 没数据 / 请求失败"，不能都显示成空白表格 -->
    <el-result
      v-if="error"
      icon="error"
      title="加载失败"
      :sub-title="errorText"
    >
      <template #extra>
        <el-button type="primary" @click="$emit('retry')">重新加载</el-button>
      </template>
    </el-result>

    <template v-else>
      <el-table
        v-loading="loading"
        :data="data"
        :row-key="rowKey"
        border
        stripe
        style="width: 100%"
        :header-cell-style="{ background: '#fafafa', color: '#303133', fontWeight: 600 }"
      >
        <el-table-column
          v-for="col in columns"
          :key="col.prop || col.label"
          :prop="col.prop"
          :label="col.label"
          :width="col.width"
          :min-width="col.minWidth"
          :align="col.align || 'left'"
          :show-overflow-tooltip="col.tooltip !== false"
          :fixed="col.fixed"
        >
          <!-- 具名插槽：列内容由使用方决定，组件本身不认识任何业务字段 -->
          <template v-if="col.slot" #default="scope">
            <slot :name="col.slot" :row="scope.row" :index="scope.$index" />
          </template>
        </el-table-column>

        <template #empty>
          <slot name="empty">
            <el-empty description="暂无数据" :image-size="90" />
          </slot>
        </template>
      </el-table>

      <div class="pager">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next, jumper"
          :total="total"
          :current-page="page"
          :page-size="pageSize"
          :page-sizes="pageSizes"
          @current-change="onPageChange"
          @size-change="onSizeChange"
        />
      </div>
    </template>
  </div>
</template>

<script setup>
/**
 * PaginationTable —— 通用分页表格（lhg 负责的复用组件）
 *
 * 设计要点（答辩会被问"为什么抽这个组件"）：
 *  1. 列配置由 columns 传入，业务差异全部走具名插槽（#status、#actions…），组件不认识业务字段；
 *  2. 分页、加载态、空态、错误态四件事收敛在这里，页面只关心数据；
 *  3. 页码变化只 emit 事件、不自己改值，父组件持有真正状态（单向数据流，便于回填查询条件）。
 */
const props = defineProps({
  /** 表格数据 */
  data: { type: Array, default: () => [] },
  /** 列配置：{ prop, label, width, minWidth, align, slot, tooltip, fixed } */
  columns: { type: Array, required: true },
  total: { type: Number, default: 0 },
  page: { type: Number, default: 1 },
  pageSize: { type: Number, default: 10 },
  pageSizes: { type: Array, default: () => [10, 20, 50, 100] },
  loading: { type: Boolean, default: false },
  /** 请求是否失败，true 时展示错误态并提示重试 */
  error: { type: Boolean, default: false },
  errorText: { type: String, default: '请检查网络或稍后重试' },
  rowKey: { type: String, default: 'id' }
})

const emit = defineEmits(['update:page', 'update:pageSize', 'change', 'retry'])

const onPageChange = (value) => {
  emit('update:page', value)
  emit('change')
}

const onSizeChange = (value) => {
  emit('update:pageSize', value)
  emit('update:page', 1) // 改每页条数后回到第一页，否则可能停在空页
  emit('change')
}
</script>

<style scoped>
.pagination-table {
  width: 100%;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>