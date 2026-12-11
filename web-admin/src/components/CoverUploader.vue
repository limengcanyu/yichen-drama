<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { coverTicket, coverUploaded } from '../api/admin'
import { rawPut } from '../api/http'
import { extOf, MAX_UPLOAD_BYTES } from '../utils/format'

const props = defineProps<{ dramaId: number; coverUrl?: string }>()
const emit = defineEmits<{ uploaded: [] }>()

const inputRef = ref<HTMLInputElement>()
const uploading = ref(false)
const percent = ref(0)

function pick() {
  inputRef.value?.click()
}

async function onChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return

  const ext = extOf(file.name)
  if (!['jpg', 'jpeg', 'png', 'webp'].includes(ext)) {
    ElMessage.warning('封面只支持 jpg / png / webp')
    return
  }
  if (file.size > 10 * 1024 * 1024) {
    ElMessage.warning('封面不要超过 10MB')
    return
  }

  uploading.value = true
  percent.value = 0
  try {
    const ticket = await coverTicket(props.dramaId, file.type || 'image/jpeg', ext)
    await rawPut(ticket.uploadUrl, file, file.type || 'image/jpeg', (p) => (percent.value = p))
    await coverUploaded(props.dramaId, ticket.key)
    ElMessage.success('封面已更新')
    emit('uploaded')
  } catch (e) {
    ElMessage.error((e as Error).message || '封面上传失败')
  } finally {
    uploading.value = false
  }
}

defineExpose({ MAX_UPLOAD_BYTES })
</script>

<template>
  <div class="cover-uploader">
    <div class="preview">
      <img v-if="coverUrl" :src="coverUrl" alt="封面" />
      <span v-else class="placeholder">暂无封面</span>
    </div>
    <div class="actions">
      <el-button :loading="uploading" @click="pick">{{ coverUrl ? '更换封面' : '上传封面' }}</el-button>
      <span v-if="uploading" class="percent">{{ percent }}%</span>
      <p class="hint">建议 3:4 竖版，jpg / png / webp，10MB 以内</p>
    </div>
    <input ref="inputRef" type="file" accept="image/jpeg,image/png,image/webp" hidden @change="onChange" />
  </div>
</template>

<style scoped>
.cover-uploader {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.preview {
  width: 120px;
  height: 160px;
  border-radius: 8px;
  overflow: hidden;
  background: #f2f3f5;
  display: flex;
  align-items: center;
  justify-content: center;
}

.preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.placeholder {
  color: #b3b8c2;
  font-size: 13px;
}

.actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.percent {
  font-size: 13px;
  color: #6b7280;
}

.hint {
  width: 100%;
  margin: 4px 0 0;
  font-size: 12px;
  color: #9aa0aa;
}
</style>