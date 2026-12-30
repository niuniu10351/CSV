<script setup>
import { downloadUrl, formatTime } from '../api.js'

defineProps({
  items: { type: Array, default: () => [] },
  activeId: { type: [Number, String], default: null },
  loading: { type: Boolean, default: false },
  error: { type: String, default: '' }
})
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
