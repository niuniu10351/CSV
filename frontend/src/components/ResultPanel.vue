<script setup>
import { computed } from 'vue'
import { downloadUrl, formatTime } from '../api.js'

const props = defineProps({
  detail: { type: Object, required: true },
  viewingHistory: { type: Boolean, default: false },
  filter: { type: String, default: 'all' }
})
const emit = defineEmits(['update:filter'])

const records = computed(() => props.detail.records || [])

const filteredRecords = computed(() => {
  if (props.filter === 'valid') {
    return records.value.filter((r) => r.valid)
  }
  if (props.filter === 'invalid') {
    return records.value.filter((r) => !r.valid)
  }
  return records.value
})

const filters = computed(() => [
  { key: 'all', label: '全部', count: props.detail.total },
  { key: 'valid', label: '合格', count: props.detail.validCount },
  { key: 'invalid', label: '不合格', count: props.detail.invalidCount }
])

const validUrl = computed(() => downloadUrl(props.detail.id, 'valid'))
const invalidUrl = computed(() => downloadUrl(props.detail.id, 'invalid'))

const emptyText = computed(() => {
  if (props.filter === 'valid') {
    return '没有合格的记录'
  }
  if (props.filter === 'invalid') {
    return '没有不合格的记录'
  }
  return '文件中没有数据记录（仅包含表头）'
})
</script>

<template>
  <section class="card result-card" data-testid="result-panel">
    <div class="result-head">
      <div class="result-title">
        <h2>校验结果</h2>
        <span class="source-badge" :class="viewingHistory ? 'badge-history' : 'badge-current'">
          {{ viewingHistory ? `历史记录 #${detail.id}` : `本次上传 #${detail.id}` }}
        </span>
      </div>
      <div class="result-meta">
        <span class="file-name" :title="detail.filename">{{ detail.filename }}</span>
        <span class="muted">上传时间：{{ formatTime(detail.uploadedAt) }}</span>
      </div>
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
