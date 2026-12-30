<script setup>
import { ref } from 'vue'

const props = defineProps({
  uploading: { type: Boolean, default: false }
})
const emit = defineEmits(['upload'])

const fileInput = ref(null)
const dragging = ref(false)

function openPicker() {
  if (!props.uploading) {
    fileInput.value && fileInput.value.click()
  }
}

function onFileChange(event) {
  const file = event.target.files && event.target.files[0]
  if (file) {
    emit('upload', file)
  }
  // 允许重复选择同一个文件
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
      <span class="hint">支持 .csv 文件，UTF-8 编码（可带 BOM），单个文件不超过 10MB</span>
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
