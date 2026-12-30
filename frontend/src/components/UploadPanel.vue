<script setup>
import { ref } from 'vue'

const props = defineProps({
  // 父组件正在上传/校验时为 true：禁用选择与拖拽，并展示“正在校验数据”的加载态
  uploading: { type: Boolean, default: false }
})
// 本组件只负责拿到 File 对象，真正的上传与结果处理由父组件通过 upload 事件完成
const emit = defineEmits(['upload'])

// 隐藏的原生文件输入框，点击拖拽区时由 JS 触发它的 click
const fileInput = ref(null)
// 拖拽悬停高亮状态
const dragging = ref(false)

/** 点击拖拽区：打开系统文件选择框（上传中不响应） */
function openPicker() {
  if (!props.uploading) {
    fileInput.value && fileInput.value.click()
  }
}

/** 文件选择框 change：取第一个文件交给父组件，并清空 value 以便再次选择同一个文件 */
function onFileChange(event) {
  const file = event.target.files && event.target.files[0]
  if (file) {
    emit('upload', file)
  }
  // 允许重复选择同一个文件（否则 input 的 value 不变时不会再触发 change）
  event.target.value = ''
}

function onDragOver() {
  if (!props.uploading) {
    dragging.value = true
  }
}

function onDragLeave() {
  dragging.value = false
}

/** 拖拽释放：取第一个文件交给父组件；是否合法（编码、表头等）完全交给后端判断 */
function onDrop(event) {
  dragging.value = false
  if (props.uploading) {
    return
  }
  const file = event.dataTransfer && event.dataTransfer.files && event.dataTransfer.files[0]
  if (file) {
    emit('upload', file)
  }
}
</script>

<template>
  <section class="card upload-card">
    <div class="card-head">
      <h2>上传名单</h2>
      <span class="hint">仅支持 .csv 文件（按扩展名识别），UTF-8 编码（可带 BOM），单个文件不超过 10MB</span>
    </div>

    <div
      class="dropzone"
      :class="{ dragging, busy: uploading }"
      role="button"
      tabindex="0"
      :aria-disabled="uploading"
      @click="openPicker"
      @keydown.enter.prevent="openPicker"
      @keydown.space.prevent="openPicker"
      @dragover.prevent="onDragOver"
      @dragleave.prevent="onDragLeave"
      @drop.prevent="onDrop"
    >
      <input
        ref="fileInput"
        class="file-input"
        type="file"
        accept=".csv,text/csv"
        data-testid="file-input"
        @change="onFileChange"
      />

      <template v-if="uploading">
        <span class="spinner" aria-hidden="true"></span>
        <div class="dropzone-text">
          <strong>正在校验数据，请稍候…</strong>
          <span>文件上传后由后端逐条检查，通常很快完成</span>
        </div>
      </template>
      <template v-else>
        <span class="dropzone-icon" aria-hidden="true">⬆</span>
        <div class="dropzone-text">
          <strong>点击选择 CSV 文件，或将文件拖拽到此处</strong>
          <span>首行为表头，需包含 name、email、department 三列（列顺序不限）</span>
        </div>
      </template>
    </div>
  </section>
</template>
