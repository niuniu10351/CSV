<script setup>
import { downloadUrl, formatTime } from '../api.js'

defineProps({
  // 历史列表（后端按时间倒序返回）：{ id, filename, uploadedAt, total, validCount, invalidCount }
  items: { type: Array, default: () => [] },
  // 当前正在查看的记录 id，用于高亮选中项
  activeId: { type: [Number, String], default: null },
  loading: { type: Boolean, default: false },
  // 加载历史失败时的错误提示
  error: { type: String, default: '' }
})
// select：点击条目打开详情；refresh：重新拉取历史列表（均由 App.vue 处理）
defineEmits(['select', 'refresh'])
</script>

<template>
  <section class="card history-card">
    <div class="history-head">
      <h2>历史记录</h2>
      <button type="button" class="btn-link" :disabled="loading" @click="$emit('refresh')">
        {{ loading ? '刷新中…' : '刷新' }}
      </button>
    </div>

    <p v-if="error" class="history-error">{{ error }}</p>

    <div v-if="loading && !items.length" class="history-empty">正在加载历史记录…</div>
    <div v-else-if="!items.length" class="history-empty">
      暂无历史记录
      <span>上传并成功解析的文件会自动保存在这里</span>
    </div>

    <ul v-else class="history-list" data-testid="history-list">
      <li
        v-for="item in items"
        :key="item.id"
        class="history-item"
        :class="{ active: item.id === activeId }"
        :data-history-id="item.id"
      >
        <button type="button" class="history-main" :title="item.filename" @click="$emit('select', item)">
          <span class="history-name">{{ item.filename }}</span>
          <span class="history-time">{{ formatTime(item.uploadedAt) }}</span>
          <span class="history-stats">
            <span>共 <b>{{ item.total }}</b></span>
            <span class="s-valid">合格 <b>{{ item.validCount }}</b></span>
            <span class="s-invalid">不合格 <b>{{ item.invalidCount }}</b></span>
          </span>
        </button>
        <div class="history-actions">
          <a :href="downloadUrl(item.id, 'valid')" download="valid.csv" @click.stop>下载 valid.csv</a>
          <a :href="downloadUrl(item.id, 'invalid')" download="invalid.csv" @click.stop>下载 invalid.csv</a>
        </div>
      </li>
    </ul>
  </section>
</template>
