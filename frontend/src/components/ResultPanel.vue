<script setup>
import { computed } from 'vue'
import { downloadUrl, formatTime } from '../api.js'

const props = defineProps({
  // 后端返回的历史详情（含统计与逐条明细），由 App.vue 传入
  detail: { type: Object, required: true },
  // 当前详情是否来自历史记录（仅影响来源徽标文案）
  viewingHistory: { type: Boolean, default: false },
  // 本次上传失败、保留的是上一次成功结果时为 true：徽标改为“上一次成功结果”并显示提示条
  stale: { type: Boolean, default: false },
  // 当前筛选条件，由父组件持有以便切换数据时重置
  filter: { type: String, default: 'all' }
})
const emit = defineEmits(['update:filter'])

// 全部明细（后端已按记录序号升序返回）
const records = computed(() => props.detail.records || [])

// 筛选只是对本页已有明细做前端过滤，不会重新请求后端
const filteredRecords = computed(() => {
  if (props.filter === 'valid') {
    return records.value.filter((r) => r.valid)
  }
  if (props.filter === 'invalid') {
    return records.value.filter((r) => !r.valid)
  }
  return records.value
})

// 三个筛选按钮的计数直接取后端统计（total = validCount + invalidCount）
const filters = computed(() => [
  { key: 'all', label: '全部', count: props.detail.total },
  { key: 'valid', label: '合格', count: props.detail.validCount },
  { key: 'invalid', label: '不合格', count: props.detail.invalidCount }
])

// 下载地址指向后端接口，由后端根据历史 id 现场生成 CSV（带 Content-Disposition 直接下载）
const validUrl = computed(() => downloadUrl(props.detail.id, 'valid'))
const invalidUrl = computed(() => downloadUrl(props.detail.id, 'invalid'))

// 表格为空时的提示文案：区分“筛选后为空”与“文件本身只有表头”
const emptyText = computed(() => {
  if (props.filter === 'valid') {
    return '没有合格的记录'
  }
  if (props.filter === 'invalid') {
    return '没有不合格的记录'
  }
  return '文件中没有数据记录（仅包含表头）'
})

// 来源徽标：失败后保留旧结果 > 历史记录 > 本次上传（三者互斥，stale 优先级最高，避免把旧结果误认为本次上传）
const badgeClass = computed(() => {
  if (props.stale) {
    return 'badge-stale'
  }
  return props.viewingHistory ? 'badge-history' : 'badge-current'
})

const badgeText = computed(() => {
  if (props.stale) {
    return `上一次成功结果 #${props.detail.id}`
  }
  return props.viewingHistory ? `历史记录 #${props.detail.id}` : `本次上传 #${props.detail.id}`
})</script>

<template>
  <section class="card result-card" data-testid="result-panel">
    <div class="result-head">
      <div class="result-title">
        <h2>校验结果</h2>
        <span class="source-badge" :class="badgeClass" data-testid="source-badge">{{ badgeText }}</span>
      </div>
      <div class="result-meta">
        <span class="file-name" :title="detail.filename">{{ detail.filename }}</span>
        <span class="muted">上传时间：{{ formatTime(detail.uploadedAt) }}</span>
      </div>
    </div>

    <div v-if="stale" class="stale-notice" role="status" data-testid="stale-notice">
      本次上传失败，下面仍然是上一次成功上传的结果（#{{ detail.id }}），仅供参考；请修正文件后重新上传。
    </div>

    <div class="stats">
      <div class="stat stat-total">
        <span class="stat-label">总记录数</span>
        <strong class="stat-value" data-testid="stat-total">{{ detail.total }}</strong>
      </div>
      <div class="stat stat-valid">
        <span class="stat-label">合格数</span>
        <strong class="stat-value" data-testid="stat-valid">{{ detail.validCount }}</strong>
      </div>
      <div class="stat stat-invalid">
        <span class="stat-label">不合格数</span>
        <strong class="stat-value" data-testid="stat-invalid">{{ detail.invalidCount }}</strong>
      </div>
    </div>

    <div class="toolbar">
      <div class="segmented" role="group" aria-label="筛选记录">
        <button
          v-for="item in filters"
          :key="item.key"
          type="button"
          class="segment"
          :class="{ active: filter === item.key }"
          :aria-pressed="filter === item.key"
          :data-testid="`filter-${item.key}`"
          @click="emit('update:filter', item.key)"
        >
          {{ item.label }}
          <span class="segment-count">{{ item.count }}</span>
        </button>
      </div>

      <div class="downloads">
        <a class="btn btn-primary" :href="validUrl" download="valid.csv" data-testid="download-valid">
          下载 valid.csv（{{ detail.validCount }} 条）
        </a>
        <a class="btn btn-ghost" :href="invalidUrl" download="invalid.csv" data-testid="download-invalid">
          下载 invalid.csv（{{ detail.invalidCount }} 条）
        </a>
      </div>
    </div>

    <div class="table-wrap">
      <table class="result-table">
        <thead>
          <tr>
            <th class="col-no">序号</th>
            <th>姓名</th>
            <th>邮箱</th>
            <th>部门</th>
            <th class="col-status">校验结果</th>
            <th>错误原因</th>
          </tr>
        </thead>
        <tbody v-if="filteredRecords.length">
          <tr
            v-for="row in filteredRecords"
            :key="row.rowNo"
            :class="{ 'row-invalid': !row.valid }"
            :data-row-no="row.rowNo"
          >
            <td class="col-no">{{ row.rowNo }}</td>
            <td>
              <span v-if="row.name">{{ row.name }}</span>
              <span v-else class="muted">—</span>
            </td>
            <td>
              <span v-if="row.email">{{ row.email }}</span>
              <span v-else class="muted">—</span>
            </td>
            <td>
              <span v-if="row.department">{{ row.department }}</span>
              <span v-else class="muted">—</span>
            </td>
            <td class="col-status">
              <span class="badge" :class="row.valid ? 'badge-valid' : 'badge-invalid'">
                {{ row.valid ? '合格' : '不合格' }}
              </span>
            </td>
            <td class="col-errors">
              <template v-if="row.errors && row.errors.length">
                <span v-for="(err, idx) in row.errors" :key="idx" class="error-item">{{ err }}</span>
              </template>
              <span v-else class="muted">—</span>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="!filteredRecords.length" class="table-empty">{{ emptyText }}</div>
    </div>

    <p class="table-note">
      下载文件均为 UTF-8 编码的 CSV 并保留表头：valid.csv 仅含合格记录的三列数据；invalid.csv 在三列数据之外增加记录序号（row_no）和全部错误原因（errors）。
    </p>
  </section>
</template>
