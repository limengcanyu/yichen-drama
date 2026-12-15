<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import {
  getCollection,
  listDramas,
  replaceCollectionItems,
  setCollectionStatus,
  updateCollection,
} from '../api/admin'
import type { AdminCollectionDetail, AdminCollectionItem, DramaBrief } from '../api/types'
import { collectionStatus, dramaStatus } from '../utils/status'
import { coverTone } from '../utils/cover'
import AppIcon from '../components/AppIcon.vue'

const route = useRoute()
const router = useRouter()

const id = computed(() => Number(route.params.id))
const detail = ref<AdminCollectionDetail>()
const loading = ref(false)
const saving = ref(false)
const itemSaving = ref(false)

const formRef = ref<FormInstance>()
const form = reactive({ name: '', summary: '', coverDramaId: null as number | null })
const rules = {
  name: [{ required: true, message: '请输入专题名', trigger: 'blur' }],
}

const addVisible = ref(false)
const candidates = ref<DramaBrief[]>([])
const candidateKeyword = ref('')
const picked = ref<number[]>([])
const candidateLoading = ref(false)

const items = computed(() => detail.value?.items ?? [])
const canPublish = computed(() => (detail.value?.status ?? 0) === 0)
async function load() {
  loading.value = true
  try {
    const data = await getCollection(id.value)
    detail.value = data
    form.name = data.name
    form.summary = data.summary ?? ''
    form.coverDramaId = data.coverDramaId ?? null
  } finally {
    loading.value = false
  }
}

async function saveBasic() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    await updateCollection(id.value, {
      name: form.name.trim(),
      summary: form.summary.trim() || undefined,
      coverDramaId: form.coverDramaId,
    })
    ElMessage.success('已保存')
    await load()
  } finally {
    saving.value = false
  }
}

/** 成员任何改动都整表重发：接口是幂等的，不需要再点一次保存。 */
async function commitItems(ids: number[], tip: string) {
  itemSaving.value = true
  try {
    await replaceCollectionItems(id.value, ids)
    ElMessage.success(tip)
    await load()
  } finally {
    itemSaving.value = false
  }
}

function move(index: number, delta: number) {
  const ids = items.value.map((item) => item.dramaId)
  const target = index + delta
  if (target < 0 || target >= ids.length) return
  const [moved] = ids.splice(index, 1)
  ids.splice(target, 0, moved)
  commitItems(ids, delta < 0 ? '已上移' : '已下移')
}

function removeItem(item: AdminCollectionItem) {
  ElMessageBox.confirm(`把「${item.title}」从专题里移出？剧本身不受影响。`, '移出成员', { type: 'warning' })
    .then(() => commitItems(items.value.filter((row) => row.dramaId !== item.dramaId).map((row) => row.dramaId), '已移出'))
    .catch(() => undefined)
}

async function openAdd() {
  picked.value = []
  candidateKeyword.value = ''
  addVisible.value = true
  await searchCandidates()
}

async function searchCandidates() {
  candidateLoading.value = true
  try {
    const page = await listDramas({
      status: 1,
      keyword: candidateKeyword.value.trim() || undefined,
      page: 1,
      size: 50,
    })
    const existing = new Set(items.value.map((item) => item.dramaId))
    candidates.value = page.list.filter((drama) => !existing.has(drama.id))
  } finally {
    candidateLoading.value = false
  }
}

async function submitAdd() {
  if (!picked.value.length) {
    ElMessage.warning('先选几部剧')
    return
  }
  const ids = [...items.value.map((item) => item.dramaId), ...picked.value]
  await commitItems(ids, `已添加 ${picked.value.length} 部`)
  addVisible.value = false
}

async function toggleStatus() {
  const next = detail.value?.status === 1 ? 0 : 1
  if (next === 1) {
    await ElMessageBox.confirm(`上架后观众端立即能看到「${form.name}」，确定上架？`, '上架', { type: 'warning' })
  } else {
    await ElMessageBox.confirm('下架后观众端立即看不到这个专题，成员不会丢。确定下架？', '下架', {
      type: 'warning',
    })
  }
  await setCollectionStatus(id.value, next)
  ElMessage.success(next === 1 ? '已上架' : '已下架')
  await load()
}

/** 封面跟着排序第一位走时，下拉里要让人看得懂「现在是第几部」。 */
function coverLabel(item: AdminCollectionItem, index: number) {
  return `${index + 1}. ${item.title}`
}

watch(id, load)
onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <div class="page-head">
      <div class="head-left">
        <el-button text class="back" @click="router.push('/collections')">
          <AppIcon name="chevron" :size="15" class="back-icon" />
          专题列表
        </el-button>
        <h2>{{ form.name || '专题编辑' }}</h2>
        <span v-if="detail" class="status" :class="`is-${collectionStatus(detail.status).type}`">
          <i />
          {{ collectionStatus(detail.status).text }}
        </span>
      </div>
      <el-tooltip
        v-if="detail && canPublish"
        :disabled="items.length > 0"
        content="先选几部剧，空专题不能上架"
        placement="top"
      >
        <span>
          <el-button
            class="ops-btn ops-btn--ok ops-btn--lg"
            :disabled="items.length === 0"
            @click="toggleStatus"
          >
            上架
          </el-button>
        </span>
      </el-tooltip>
      <el-button v-else-if="detail" class="ops-btn ops-btn--danger ops-btn--lg" @click="toggleStatus">
        下架
      </el-button>
    </div>

    <div class="grid">
      <section class="panel">
        <header class="panel-head">
          <h3>基本信息</h3>
          <span class="muted">专题名与文案会出现在观众端专题卡上</span>
        </header>
        <el-form ref="formRef" :model="form" :rules="rules" label-width="76px" class="form">
          <el-form-item label="专题名" prop="name">
            <el-input v-model="form.name" maxlength="32" show-word-limit placeholder="例如：先婚后爱" />
          </el-form-item>
          <el-form-item label="一句话">
            <el-input
              v-model="form.summary"
              maxlength="120"
              show-word-limit
              placeholder="观众卡上的那句文案，不填就只显示专题名"
            />
          </el-form-item>
          <el-form-item label="封面">
            <el-select v-model="form.coverDramaId" placeholder="跟随排序第一位" clearable style="width: 100%">
              <el-option
                v-for="(item, index) in items"
                :key="item.dramaId"
                :label="coverLabel(item, index)"
                :value="item.dramaId"
              />
            </el-select>
            <p class="hint">不选就取排第一的成员剧封面；封面只能从成员里选。</p>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="saving" @click="saveBasic">保存</el-button>
          </el-form-item>
        </el-form>
      </section>

      <section class="panel members">
        <header class="panel-head">
          <h3>成员</h3>
          <span class="muted">共 {{ items.length }} 部 · 顺序就是观众端的顺序，改完立即生效</span>
          <el-button class="add" @click="openAdd">
            <AppIcon name="plus" :size="14" class="btn-icon" />
            添加剧集
          </el-button>
        </header>

        <div v-if="items.length" class="rows" v-loading="itemSaving">
          <div v-for="(item, index) in items" :key="item.dramaId" class="row">
            <span class="no">{{ index + 1 }}</span>
            <div class="cover" :class="`cover-tone-${coverTone(item.title)}`">
              <img v-if="item.coverUrl" :src="item.coverUrl" alt="" />
              <span v-else>{{ item.title.slice(0, 1) }}</span>
            </div>
            <div class="row-meta">
              <span class="row-title">{{ item.title }}</span>
              <span class="row-sub">
                <span class="status" :class="`is-${dramaStatus(item.dramaStatus).type}`">
                  <i />
                  {{ dramaStatus(item.dramaStatus).text }}
                </span>
                <template v-if="item.subtitle"> · {{ item.subtitle }}</template>
                <template v-if="detail?.coverDramaId === item.dramaId"> · 当前封面</template>
              </span>
            </div>
            <div class="ops">
              <el-button
                size="small"
                class="ops-btn ops-btn--neutral"
                :disabled="index === 0 || itemSaving"
                @click="move(index, -1)"
              >
                上移
              </el-button>
              <el-button
                size="small"
                class="ops-btn ops-btn--neutral"
                :disabled="index === items.length - 1 || itemSaving"
                @click="move(index, 1)"
              >
                下移
              </el-button>
              <el-button size="small" class="ops-btn ops-btn--danger" :disabled="itemSaving" @click="removeItem(item)">
                移出
              </el-button>
            </div>
          </div>
        </div>
        <el-empty v-else description="还没有成员，点右上「添加剧集」从已上线剧里选" />
      </section>
    </div>

    <el-dialog v-model="addVisible" title="添加剧集" width="560px">
      <div class="add-toolbar">
        <el-input
          v-model="candidateKeyword"
          placeholder="搜剧名"
          clearable
          class="add-search"
          @keyup.enter="searchCandidates"
          @clear="searchCandidates"
        >
          <template #prefix>
            <AppIcon name="search" :size="15" />
          </template>
        </el-input>
        <el-button @click="searchCandidates">搜索</el-button>
        <span class="muted">只列已上线的剧，已在专题里的不重复出现</span>
      </div>
      <div v-loading="candidateLoading" class="candidate-wrap">
        <el-checkbox-group v-model="picked" class="candidate-list">
          <el-checkbox v-for="drama in candidates" :key="drama.id" :value="drama.id" class="candidate">
            <div class="cover" :class="`cover-tone-${coverTone(drama.title)}`">
              <img v-if="drama.coverUrl" :src="drama.coverUrl" alt="" />
              <span v-else>{{ drama.title.slice(0, 1) }}</span>
            </div>
            <span class="candidate-title">{{ drama.title }}</span>
            <span class="candidate-sub">{{ drama.readyEpisodes }}/{{ drama.totalEpisodes }} 集可播</span>
          </el-checkbox>
        </el-checkbox-group>
        <el-empty v-if="!candidateLoading && !candidates.length" description="没有可添加的剧" />
      </div>
      <template #footer>
        <el-button @click="addVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!picked.length" @click="submitAdd">添加 {{ picked.length || '' }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.head-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.back {
  padding: 0 4px;
  color: var(--yc-ink-3);
}

.back-icon {
  transform: rotate(180deg);
  margin-right: 2px;
}

.grid {
  display: grid;
  grid-template-columns: 380px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

@media (max-width: 1180px) {
  .grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

.panel {
  padding: 18px 20px;
}

.panel-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 16px;
}

.panel-head h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--yc-ink);
}

.panel-head .add {
  margin-left: auto;
  align-self: center;
}

.btn-icon {
  margin-right: 5px;
}

.hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--yc-ink-3);
}

.rows {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: calc(100vh - 300px);
  overflow-y: auto;
  padding-right: 4px;
}

.row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border: 1px solid var(--yc-border);
  border-radius: var(--yc-radius-sm);
  background: var(--yc-surface-2, rgba(255, 255, 255, 0.02));
}

.no {
  width: 20px;
  flex: none;
  text-align: center;
  font-size: 12px;
  color: var(--yc-ink-3);
  font-variant-numeric: tabular-nums;
}

.cover {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 46px;
  flex: none;
  overflow: hidden;
  border-radius: var(--yc-radius-sm);
  background: linear-gradient(150deg, #2b303c, #4b5563);
  color: rgba(255, 255, 255, 0.85);
  font-size: 14px;
}

.cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.row-meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  flex: 1;
}

.row-title {
  font-size: 14px;
  color: var(--yc-ink);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.row-sub {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--yc-ink-3);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--yc-ink-2);
}

.status i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--yc-ink-3);
}

.status.is-success i {
  background: var(--yc-success);
  box-shadow: 0 0 0 3px rgba(31, 157, 85, 0.12);
}

.status.is-danger i {
  background: var(--yc-danger);
  box-shadow: 0 0 0 3px rgba(214, 69, 69, 0.12);
}

.status.is-info i {
  background: #9aa3b2;
  box-shadow: 0 0 0 3px rgba(154, 163, 178, 0.14);
}

.add-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.add-search {
  width: 220px;
}

.candidate-wrap {
  max-height: 360px;
  overflow-y: auto;
}

.candidate-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.candidate {
  display: flex;
  align-items: center;
  width: 100%;
  height: auto;
  margin: 0;
  padding: 8px 10px;
  border-radius: var(--yc-radius-sm);
}

.candidate:hover {
  background: var(--yc-surface-2, rgba(0, 0, 0, 0.03));
}

.candidate :deep(.el-checkbox__label) {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-width: 0;
}

.candidate-title {
  font-size: 13px;
  color: var(--yc-ink);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.candidate-sub {
  margin-left: auto;
  font-size: 12px;
  color: var(--yc-ink-3);
  flex: none;
}
</style>