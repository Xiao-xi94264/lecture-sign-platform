<template>
  <div class="board" :class="{ 'board--compact': compact }">
    <!-- 讲台：所有座位朝向它，画在最上面才有"坐在哪儿"的感觉 -->
    <div class="stage">讲台 / 屏幕</div>

    <div class="board-scroll">
      <!-- 列号：和下面座位列对齐，找座时先看列再看排 -->
      <div class="col-ruler">
        <span class="row-label-holder" />
        <span
          v-for="col in colNumbers"
          :key="'c' + col"
          class="col-num"
          :class="{ 'col-num--aisle': col === aisleCol }"
        >{{ col }}</span>
      </div>

      <!-- 分区渲染：每个区自带标题和留白，区与区之间能一眼分开 -->
      <div v-for="block in blocks" :key="block.zone" class="zone-block">
        <div class="zone-head">
          <span class="zone-name">{{ block.zone }} 区</span>
          <span class="zone-sub">{{ block.zoneSub }}</span>
          <span class="zone-count">{{ block.available }} 空 / {{ block.total }} 座</span>
        </div>

        <div v-for="row in block.rows" :key="block.zone + '-' + row.rowNo" class="seat-row">
          <span class="row-label">{{ row.rowLabel }}</span>
          <template v-for="seat in row.seats" :key="seat.seatNo">
            <button
              v-if="interactive"
              class="seat"
              :class="['seat--' + seat.state.toLowerCase(), { 'seat--gap': seat.colNo === aisleCol }]"
              :disabled="seat.state !== 'AVAILABLE'"
              :title="`${seat.seatNo} · ${seat.stateName}${seat.positionDesc ? ' · ' + seat.positionDesc : ''}`"
              @click="$emit('pick', seat.seatNo)"
            >
              {{ seat.colNo }}
            </button>
            <div
              v-else
              class="seat"
              :class="['seat--' + seat.state.toLowerCase(), { 'seat--gap': seat.colNo === aisleCol }]"
              :title="`${seat.seatNo} · ${seat.stateName}`"
            >
              {{ seat.colNo }}
            </div>
          </template>
        </div>
      </div>
    </div>

    <div class="legend">
      <span><i class="dot dot--available" />可选 <b>{{ counts.AVAILABLE }}</b></span>
      <span><i class="dot dot--mine" />我的座位 <b>{{ counts.MINE }}</b></span>
      <span><i class="dot dot--occupied" />已被选 <b>{{ counts.OCCUPIED }}</b></span>
      <span><i class="dot dot--disabled" />停用 <b>{{ counts.DISABLED }}</b></span>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 座位图通用渲染组件（学生选座 / 管理员只读查看 / 场地管理预览共用）。
 *
 * 三件事前端不做，全部是后端算好的：座位状态（可选/已占/我的/停用）、
 * 区域划分（A/B/C 区）、位置描述。组件只负责"怎么摆好看"：
 * 1. 按区分块，块之间留白，不再是一整片 10×6 的格子让人分不清前后；
 * 2. 每排左侧标排号，顶部标列号；
 * 3. 中间列后面留一条过道缝（col === aisleCol 时多一段右边距），
 *    找座时能认出"我在这条过道的左边还是右边"。
 */
const props = defineProps({
  seatMap: { type: Object, required: true },
  /** true = 学生选座（可点）；false = 管理员/预览（只读） */
  interactive: { type: Boolean, default: false },
  compact: { type: Boolean, default: false }
})

defineEmits(['pick'])

const zoneSub = { A: '前区 · 靠讲台', B: '中区', C: '后区 · 靠后门' }

const cols = computed(() => Number(props.seatMap?.cols) || 10)
const aisleCol = computed(() => Math.floor(cols.value / 2))
const colNumbers = computed(() => Array.from({ length: cols.value }, (_, i) => i + 1))

function rowLetter(row) {
  if (row <= 26) return String.fromCharCode(64 + row)
  const first = Math.floor((row - 1) / 26)
  const second = ((row - 1) % 26) + 1
  return String.fromCharCode(64 + first) + String.fromCharCode(64 + second)
}

/** 按 zone 分组，再按排分组；组的顺序固定 A/B/C，未知区兜底到最后 */
const blocks = computed(() => {
  const seats = props.seatMap?.seats || []
  const order = ['A', 'B', 'C']
  const byZone = new Map()

  for (const seat of seats) {
    const zone = seat.zone || 'B'
    if (!byZone.has(zone)) byZone.set(zone, new Map())
    const rowsOfZone = byZone.get(zone)
    if (!rowsOfZone.has(seat.rowNo)) rowsOfZone.set(seat.rowNo, [])
    rowsOfZone.get(seat.rowNo).push(seat)
  }

  const zones = [...byZone.keys()].sort((a, b) => {
    const ia = order.indexOf(a) === -1 ? 99 : order.indexOf(a)
    const ib = order.indexOf(b) === -1 ? 99 : order.indexOf(b)
    return ia - ib
  })

  return zones.map((zone) => {
    const rowsOfZone = byZone.get(zone)
    const rows = [...rowsOfZone.keys()].sort((a, b) => a - b).map((rowNo) => ({
      rowNo,
      rowLabel: rowLetter(rowNo),
      seats: rowsOfZone.get(rowNo).sort((a, b) => a.colNo - b.colNo)
    }))
    const all = rows.flatMap((r) => r.seats)
    return {
      zone,
      zoneSub: zoneSub[zone] || '',
      rows,
      cols: Array.from({ length: cols.value }, (_, i) => i + 1),
      total: all.length,
      available: all.filter((s) => s.state === 'AVAILABLE').length
    }
  })
})

const counts = computed(() => {
  const seats = props.seatMap?.seats || []
  const result = { AVAILABLE: 0, OCCUPIED: 0, MINE: 0, DISABLED: 0 }
  for (const seat of seats) {
    if (result[seat.state] !== undefined) result[seat.state] += 1
  }
  return result
})
</script>

<style scoped>
.board {
  width: 100%;
}

.stage {
  margin: 0 auto 14px;
  width: 52%;
  text-align: center;
  font-size: 12px;
  letter-spacing: 6px;
  color: var(--el-text-color-secondary);
  background: linear-gradient(180deg, var(--el-fill-color), transparent);
  border-radius: 8px;
  padding: 7px 0;
}

.board-scroll {
  overflow-x: auto;
  padding-bottom: 4px;
}

.col-ruler {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 4px;
}

.row-label-holder {
  width: 20px;
  flex: 0 0 20px;
}

.col-num {
  width: 26px;
  flex: 0 0 26px;
  text-align: center;
  font-size: 10px;
  color: var(--el-text-color-placeholder);
}

.col-num--aisle {
  margin-right: 12px;
}

.zone-block {
  margin-bottom: 14px;
}

.zone-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0 0 6px 24px;
  font-size: 11px;
}

.zone-name {
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.zone-sub {
  color: var(--el-text-color-placeholder);
}

.zone-count {
  color: var(--el-text-color-placeholder);
}

.seat-row {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 5px;
}

.row-label {
  width: 20px;
  flex: 0 0 20px;
  text-align: center;
  font-size: 10px;
  color: var(--el-text-color-placeholder);
}

.seat {
  width: 26px;
  height: 24px;
  flex: 0 0 26px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 10px;
  border-radius: 5px;
  border: 1px solid var(--el-color-primary-light-7);
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  cursor: not-allowed;
  padding: 0;
  transition: transform 0.12s, box-shadow 0.12s;
}

.seat--gap {
  margin-right: 12px;
}

.seat--available {
  cursor: pointer;
}

.seat--available:hover {
  transform: translateY(-2px);
  box-shadow: 0 4px 10px rgba(47, 134, 255, 0.25);
  background: var(--el-color-primary-light-8);
}

.seat--occupied {
  background: #f2f3f5;
  color: #b1b3b8;
  border-color: #e4e7ed;
}

.seat--mine {
  background: var(--el-color-primary);
  color: #fff;
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 2px var(--el-color-primary-light-7);
}

.seat--disabled {
  background: repeating-linear-gradient(45deg, #f5f7fa, #f5f7fa 3px, #e9ecf1 3px, #e9ecf1 6px);
  color: #c0c4cc;
  border-color: #e4e7ed;
}

.legend {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  margin-top: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.legend b {
  color: var(--el-text-color-primary);
}

.dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 3px;
  margin-right: 4px;
  vertical-align: middle;
}

.dot--available {
  background: var(--el-color-primary-light-7);
}

.dot--mine {
  background: var(--el-color-primary);
}

.dot--occupied {
  background: #dcdfe6;
}

.dot--disabled {
  background: #e9ecf1;
}

.board--compact .seat {
  width: 20px;
  height: 18px;
  flex: 0 0 20px;
  font-size: 9px;
}

.board--compact .col-num {
  width: 20px;
  flex: 0 0 20px;
}

.board--compact .zone-head {
  margin-bottom: 4px;
}
</style>