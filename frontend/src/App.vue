<script setup>
import { onMounted, ref } from 'vue'
import { uploadCsv, fetchHistory, fetchDetail } from './api.js'
import UploadPanel from './components/UploadPanel.vue'
import ResultPanel from './components/ResultPanel.vue'
import HistoryPanel from './components/HistoryPanel.vue'

const detail = ref(null)
const viewingHistory = ref(false)
const uploading = ref(false)
const errorMessage = ref('')
const history = ref([])
const historyLoading = ref(false)
const historyError = ref('')
const filter = ref('all')

async function refreshHistory() {
  historyLoading.value = true
  historyError.value = ''
  try {
    history.value = await fetchHistory()
  } catch (e) {
    historyError.value = e.message || '加载历史记录失败'
  } finally {
    historyLoading.value = false
  }
}

async function handleUpload(file) {
  if (!file || uploading.value) {
    return
  }
  errorMessage.value = ''
  uploading.value = true
  filter.value = 'all'
  try {
    const data = await uploadCsv(file)
    detail.value = data
    viewingHistory.value = false
    await refreshHistory()
  } catch (e) {
    errorMessage.value = e.message || '上传失败，请稍后重试'
  } finally {
    uploading.value = false
  }
}

async function openHistory(item) {
  if (!item) {
    return
  }
  errorMessage.value = ''
  filter.value = 'all'
  try {
    detail.value = await fetchDetail(item.id)
    viewingHistory.value = true
  } catch (e) {
    errorMessage.value = e.message || '打开历史记录失败'
    await refreshHistory()
  }
}

onMounted(refreshHistory)
</script>

<template>
  <div class="app">
    <header class="app-header">
      <div class="brand">
        <span class="brand-logo" aria-hidden="true">CSV</span>
        <div class="brand-text">
          <h1>人员名单 CSV 校验</h1>
          <p>上传名单文件，自动检查必填项、邮箱格式与重复邮箱，并支持下载结果与查看历史</p>
        </div>
      </div>
    </header>

    <main class="layout">
      <section class="main-column">
        <UploadPanel :uploading="uploading" @upload="handleUpload" />

        <div v-if="errorMessage" class="alert alert-error" role="alert">
          <span class="alert-icon" aria-hidden="true">!</span>
          <div class="alert-body">
            <strong>处理失败</strong>
            <span>{{ errorMessage }}</span>
          </div>
        </div>

        <ResultPanel
          v-if="detail"
          :detail="detail"
          :viewing-history="viewingHistory"
          :filter="filter"
          @update:filter="filter = $event"
        />

        <div v-else class="card placeholder-card">
          <div class="placeholder-icon" aria-hidden="true">📄</div>
          <h2>还没有校验结果</h2>
          <p>选择或拖入一份 UTF-8 编码的 CSV 文件（需包含 name、email、department 三列），校验结果会显示在这里。</p>
        </div>
      </section>

      <aside class="side-column">
        <HistoryPanel
          :items="history"
          :active-id="detail ? detail.id : null"
          :loading="historyLoading"
          :error="historyError"
          @select="openHistory"
          @refresh="refreshHistory"
        />
      </aside>
    </main>
  </div>
</template>
