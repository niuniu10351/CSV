<script setup>
import { onMounted, ref } from 'vue'
import { uploadCsv, fetchHistory, fetchDetail } from './api.js'
import UploadPanel from './components/UploadPanel.vue'
import ResultPanel from './components/ResultPanel.vue'
import HistoryPanel from './components/HistoryPanel.vue'

// ---------------- 页面状态（全部来自后端返回，前端不保存任何校验结果副本） ----------------
// 当前展示的校验结果：{ id, filename, uploadedAt, total, validCount, invalidCount, records[] }
const detail = ref(null)
// 当前结果来自“点击历史记录”还是“刚刚上传”，仅用于结果区的来源标记
const viewingHistory = ref(false)
// 本次上传失败、但页面上仍保留着上一次成功的结果时为 true：
// 结果区会标注“上一次成功结果”，避免用户把旧结果当成刚上传（失败）文件的结果
const staleResult = ref(false)
// 是否正在上传/校验中：为 true 时上传区显示加载态并禁止重复提交
const uploading = ref(false)
// 上传或打开历史失败时的用户可读提示（显示在上传区下方）
const errorMessage = ref('')
// 历史记录列表（后端已按时间倒序返回）
const history = ref([])
const historyLoading = ref(false)
// 历史列表加载失败时的提示（显示在右侧历史卡片内，不影响主区域）
const historyError = ref('')
// 结果表格的筛选条件：'all' | 'valid' | 'invalid'；每次上传/切换历史都重置为 all
const filter = ref('all')

/** 拉取历史列表；失败只影响历史面板，不覆盖主区域已有的结果 */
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

/**
 * 上传并校验：POST /api/uploads → 成功后展示返回的详情，并刷新历史列表。
 * 失败（后端返回 400：非 .csv 文件、空文件、缺列、解析失败、编码错误等）时不改动当前结果，
 * 只在页面顶部给出原因；若之前已有成功结果，则把该结果标记为“上一次成功结果”而不重置筛选条件。
 */
async function handleUpload(file) {
  if (!file || uploading.value) {
    return
  }
  errorMessage.value = ''
  uploading.value = true
  try {
    const data = await uploadCsv(file)
    detail.value = data
    viewingHistory.value = false
    staleResult.value = false
    filter.value = 'all'
    await refreshHistory()
  } catch (e) {
    errorMessage.value = e.message || '上传失败，请稍后重试'
    // 旧结果仍然展示，但要明确标注它不是本次失败文件的结果
    staleResult.value = detail.value !== null
  } finally {
    uploading.value = false
  }
}

/** 打开某条历史记录：GET /api/history/{id} → 用返回的详情覆盖当前结果，并标记来源为历史记录 */
async function openHistory(item) {
  if (!item) {
    return
  }
  errorMessage.value = ''
  filter.value = 'all'
  try {
    detail.value = await fetchDetail(item.id)
    viewingHistory.value = true
    staleResult.value = false
  } catch (e) {
    // 记录可能已被清理：给出提示并刷新列表，保持列表与后端一致
    errorMessage.value = e.message || '打开历史记录失败'
    await refreshHistory()
  }
}

// 首屏加载历史记录（刷新页面后历史仍可查看）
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
          :stale="staleResult"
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
