<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { deleteEpisode, offlineEpisode, onlineEpisode } from '../api/admin'
import type { AdminEpisode } from '../api/types'
import { episodeStatus } from '../utils/status'
import { formatDuration } from '../utils/format'

defineProps<{
  episodes: AdminEpisode[]
  uploadingId: number | null
  percent: number
  dramaOnline: boolean
  canDelete: boolean
}>()
const emit = defineEmits<{
  edit: [AdminEpisode]
  upload: [AdminEpisode]
  refresh: []
}>()

async function toggle(episode: AdminEpisode) {
  const offline = episode.status === 1
  await ElMessageBox.confirm(
    offline ? `下架后第 ${episode.no} 集前台不可播，确定下架？` : `恢复第 ${episode.no} 集可播？`,
    offline ? '下架分集' : '恢复分集',
    { type: 'warning' }
  )
  if (offline) {
    await offlineEpisode(episode.id)
    ElMessage.success('该集已下架')
  } else {
    await onlineEpisode(episode.id)
    ElMessage.success('该集已恢复')
  }
  emit('refresh')
}

async function remove(episode: AdminEpisode) {
  await ElMessageBox.confirm(
    `删除第 ${episode.no} 集会清掉转码任务、观看进度与存储文件，不可恢复。已有用户解锁过这一集会被拒绝（只能下架）。确定删除？`,
    '删除分集',
    { type: 'warning', confirmButtonText: '删除' }
  )
  await deleteEpisode(episode.id)
  ElMessage.success('已删除')
  emit('refresh')
}

function uploadHint(episode: AdminEpisode) {
  if (episode.status === 1) return '重新上传会把这集置为待转码，转码完成后自动恢复'
  if (episode.status === 3) return '重新上传会把这集置为待转码，需转码成功后再恢复'
  return ''
}
</script>

<template>
  <el-table :data="episodes" class="episode-table" scrollbar-always-on>
    <el-table-column prop="no" label="集号" width="48" />
    <el-table-column label="标题" min-width="120">
      <template #default="{ row }">{{ row.title || `第 ${row.no} 集` }}</template>
    </el-table-column>
    <el-table-column label="时长" width="68">
      <template #default="{ row }">{{ formatDuration(row.durationSec) }}</template>
    </el-table-column>
    <el-table-column label="免费" width="72">
      <template #default="{ row }">
        <el-tag v-if="row.free" type="success" size="small">免费</el-tag>
        <span v-else class="price">{{ row.coinPrice }} 金币</span>
      </template>
    </el-table-column>
    <el-table-column label="状态" width="88">
      <template #default="{ row }">
        <el-tooltip :disabled="!row.transcodeError" :content="row.transcodeError || ''">
          <el-tag :type="episodeStatus(row.status).type" size="small">
            {{ episodeStatus(row.status).text }}
          </el-tag>
        </el-tooltip>
      </template>
    </el-table-column>
    <el-table-column label="操作" width="184" fixed="right">
      <template #default="{ row }">
        <div class="eps-ops">
        <el-button link type="primary" @click="emit('edit', row)">编辑</el-button>
        <el-tooltip :content="uploadHint(row)" :disabled="!uploadHint(row)">
          <span>
            <el-button
              link
              type="primary"
              :loading="uploadingId === row.id"
              :disabled="uploadingId !== null && uploadingId !== row.id"
              @click="emit('upload', row)"
            >
              {{ uploadingId === row.id ? `上传中 ${percent}%` : '上传源片' }}
            </el-button>
          </span>
        </el-tooltip>
        <el-button v-if="row.status === 1" link type="danger" @click="toggle(row)">下架</el-button>
        <el-button v-else-if="row.status === 3" link type="success" @click="toggle(row)">恢复</el-button>
        <el-button v-if="canDelete && !dramaOnline" link type="danger" @click="remove(row)">删除</el-button>
        </div>
      </template>
    </el-table-column>
    <template #empty>
      <el-empty description="还没有分集，先新建一集" />
    </template>
  </el-table>
</template>

<style scoped>
.price {
  font-size: 13px;
  color: #6b7280;
}

/* link 按钮默认只靠 12px 左边距分家，四种动作连排时会读成一串「编辑上传源片下架」；
   统一用 flex gap，并按「改 / 传 / 状态」三段给稍大的间距 */
.eps-ops {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 12px;
}

.eps-ops .el-button + .el-button {
  margin-left: 0;
}
</style>