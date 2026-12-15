<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import {
  fetchCategories,
  getDrama,
  offlineDrama,
  publishDrama,
  updateDrama,
} from '../api/admin'
import type { AdminEpisode, Category, DramaDetail } from '../api/types'
import { canOffline, canPublish, dramaStatus } from '../utils/status'
import { useUploader } from '../composables/useUploader'
import CoverUploader from '../components/CoverUploader.vue'
import EpisodeTable from '../components/EpisodeTable.vue'
import EpisodeFormDialog from '../components/EpisodeFormDialog.vue'
import { can } from '../utils/adminRules'
import { useAdminAuthStore } from '../stores/adminAuth'

const route = useRoute()
const router = useRouter()
const auth = useAdminAuthStore()
const canDelete = computed(() => can(auth.user?.capabilities, 'CONTENT_DELETE'))
const dramaId = Number(route.params.id)

const drama = ref<DramaDetail | null>(null)
const categories = ref<Category[]>([])
const loading = ref(false)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ title: '', subtitle: '', categoryId: undefined as number | undefined, description: '' })
const rules = { title: [{ required: true, message: '请输入剧名', trigger: 'blur' }] }

const dialogVisible = ref(false)
const editing = ref<AdminEpisode | null>(null)
const uploader = useUploader()
const uploadingId = ref<number | null>(null)
const fileInput = ref<HTMLInputElement>()
const pendingEpisode = ref<AdminEpisode | null>(null)

let timer: number | undefined

const readyCount = computed(() => drama.value?.episodes.filter((e) => e.status === 1).length ?? 0)
const nextNo = computed(() => {
  const list = drama.value?.episodes ?? []
  return list.reduce((max, e) => Math.max(max, e.no), 0) + 1
})
const hasPending = computed(() => drama.value?.episodes.some((e) => e.status === 0) ?? false)
const publishDisabledReason = computed(() => {
  if (!drama.value) return ''
  if (readyCount.value === 0) return '还没有可播的分集，先上传并等转码完成'
  if (!drama.value.episodes.some((e) => e.status === 1 && e.free)) return '至少需要一集免费且可播'
  return ''
})

function fillForm(data: DramaDetail) {
  form.title = data.title
  form.subtitle = data.subtitle ?? ''
  form.categoryId = data.categoryId ?? undefined
  form.description = data.description ?? ''
}

async function load() {
  loading.value = true
  try {
    const data = await getDrama(dramaId)
    drama.value = data
    fillForm(data)
  } catch {
    // 404 等错误由拦截器提示，这里回列表
    router.replace('/dramas')
  } finally {
    loading.value = false
  }
}

async function saveBasic() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    await updateDrama(dramaId, {
      title: form.title.trim(),
      subtitle: form.subtitle.trim() || undefined,
      categoryId: form.categoryId ?? null,
      description: form.description.trim() || undefined,
    })
    ElMessage.success('已保存')
    await load()
  } finally {
    saving.value = false
  }
}

async function doPublish() {
  await ElMessageBox.confirm('上架后前台立即可见，确定上架？', '上架', { type: 'warning' })
  await publishDrama(dramaId)
  ElMessage.success('已上架')
  await load()
}

async function doOffline() {
  await ElMessageBox.confirm('下架后前台立即不可见，确定下架？', '下架', { type: 'warning' })
  await offlineDrama(dramaId)
  ElMessage.success('已下架')
  await load()
}

function openCreateEpisode() {
  editing.value = null
  dialogVisible.value = true
}

function openEditEpisode(episode: AdminEpisode) {
  editing.value = episode
  dialogVisible.value = true
}

function pickFile(episode: AdminEpisode) {
  pendingEpisode.value = episode
  fileInput.value?.click()
}

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  const episode = pendingEpisode.value
  pendingEpisode.value = null
  if (!file || !episode) return

  if (episode.status !== 0) {
    await ElMessageBox.confirm('重新上传会把这集置为待转码，确定继续？', '重新上传', { type: 'warning' })
  }
  uploadingId.value = episode.id
  const result = await uploader.uploadEpisode(episode.id, file)
  uploadingId.value = null
  if (result) {
    ElMessage.success('已上传，正在转码')
    await load()
    startPolling()
  } else if (uploader.error.value) {
    ElMessage.error(uploader.error.value)
  }
}

function startPolling() {
  stopPolling()
  timer = window.setInterval(async () => {
    if (document.hidden) return
    await load()
    if (!hasPending.value) stopPolling()
  }, 5000)
}

function stopPolling() {
  if (timer) {
    clearInterval(timer)
    timer = undefined
  }
}

onMounted(async () => {
  fetchCategories().then((list) => (categories.value = list)).catch(() => undefined)
  await load()
  if (hasPending.value) startPolling()
})

onBeforeUnmount(stopPolling)
</script>

<template>
  <div v-loading="loading" class="page">
    <div class="topbar">
      <el-button link @click="router.push('/dramas')">‹ 返回列表</el-button>
      <span class="title">{{ drama?.title || '' }}</span>
      <el-tag v-if="drama" :type="dramaStatus(drama.status).type" size="small">
        {{ dramaStatus(drama.status).text }}
      </el-tag>
      <span class="spacer" />
      <el-button v-if="drama" plain @click="router.push(`/dramas/${drama.id}/insight`)">看数据</el-button>
      <el-tooltip v-if="drama && canPublish(drama.status)" :disabled="!publishDisabledReason" :content="publishDisabledReason">
        <span>
          <el-button
            class="ops-btn ops-btn--ok ops-btn--lg"
            :disabled="Boolean(publishDisabledReason)"
            @click="doPublish"
          >
            上架
          </el-button>
        </span>
      </el-tooltip>
      <el-button
        v-if="drama && canOffline(drama.status)"
        class="ops-btn ops-btn--danger ops-btn--lg"
        @click="doOffline"
      >
        下架
      </el-button>
    </div>

    <el-card shadow="never" class="block">
      <template #header><span class="block-title">基本信息</span></template>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="76px" class="basic-form">
        <el-form-item label="剧名" prop="title">
          <el-input v-model="form.title" maxlength="64" show-word-limit />
        </el-form-item>
        <el-form-item label="卖点">
          <el-input v-model="form.subtitle" maxlength="128" show-word-limit />
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="form.categoryId" placeholder="选择分类" clearable style="width: 100%">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="form.description" type="textarea" :rows="4" maxlength="2000" show-word-limit />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="saveBasic">保存</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="block">
      <template #header><span class="block-title">封面</span></template>
      <CoverUploader v-if="drama" :drama-id="dramaId" :cover-url="drama.coverUrl" @uploaded="load" />
    </el-card>

    <el-card shadow="never" class="block">
      <template #header>
        <div class="block-header">
          <span class="block-title">分集（{{ readyCount }} / {{ drama?.episodes.length ?? 0 }} 可播）</span>
          <el-button type="primary" size="small" @click="openCreateEpisode">新建分集</el-button>
        </div>
      </template>
      <EpisodeTable
        v-if="drama"
        :episodes="drama.episodes"
        :uploading-id="uploadingId"
        :percent="uploader.percent.value"
        :drama-online="drama.status === 1"
        :can-delete="canDelete"
        @edit="openEditEpisode"
        @upload="pickFile"
        @refresh="load"
      />
      <input ref="fileInput" type="file" accept="video/mp4" hidden @change="onFileChange" />
    </el-card>

    <EpisodeFormDialog
      v-model:visible="dialogVisible"
      :drama-id="dramaId"
      :episode="editing"
      :next-no="nextNo"
      @saved="load"
    />
  </div>
</template>

<style scoped>
/* 表单不该拉满整块卡片：一屏宽的输入框读起来找不到起止 */
.basic-form {
  max-width: 720px;
}

.page {
  display: flex;
  flex-direction: column;
  gap: var(--yc-gap);
}

.topbar {
  display: flex;
  align-items: center;
  gap: 10px;
  background: var(--yc-surface);
  border: 1px solid var(--yc-border);
  border-radius: var(--yc-radius);
  padding: 12px 18px;
}

.title {
  font-size: 15px;
  font-weight: 600;
  color: var(--yc-ink);
}

.spacer {
  flex: 1;
}

.block {
  border-radius: var(--yc-radius);
}

.block-title {
  font-weight: 600;
  color: var(--yc-ink);
}

.block-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.basic-form {
  max-width: 640px;
}
</style>