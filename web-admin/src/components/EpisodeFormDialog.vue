<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance } from 'element-plus'
import { createEpisode, updateEpisode } from '../api/admin'
import type { AdminEpisode } from '../api/types'

const props = defineProps<{
  visible: boolean
  dramaId: number
  episode?: AdminEpisode | null
  nextNo?: number
}>()
const emit = defineEmits<{ 'update:visible': [boolean]; saved: [] }>()

const formRef = ref<FormInstance>()
const submitting = ref(false)
const isEdit = ref(false)
const form = reactive({ no: 1, title: '', free: true, coinPrice: 0 })
const rules = {
  no: [{ required: true, message: '请输入集号', trigger: 'blur' }],
  coinPrice: [
    {
      validator: (_rule: unknown, value: number, callback: (e?: Error) => void) => {
        if (!form.free && (!value || value < 1)) {
          callback(new Error('付费集至少 1 金币'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
}

watch(
  () => props.visible,
  (open) => {
    if (!open) return
    isEdit.value = Boolean(props.episode)
    if (props.episode) {
      form.no = props.episode.no
      form.title = props.episode.title ?? ''
      form.free = props.episode.free
      form.coinPrice = props.episode.coinPrice
    } else {
      form.no = props.nextNo ?? 1
      form.title = ''
      form.free = true
      form.coinPrice = 0
    }
  }
)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    if (isEdit.value && props.episode) {
      await updateEpisode(props.episode.id, {
        title: form.title.trim() || undefined,
        free: form.free,
        coinPrice: form.free ? 0 : form.coinPrice,
      })
      ElMessage.success('已保存')
    } else {
      await createEpisode(props.dramaId, {
        no: form.no,
        title: form.title.trim() || undefined,
        free: form.free,
        coinPrice: form.free ? 0 : form.coinPrice,
      })
      ElMessage.success('已新建分集')
    }
    emit('update:visible', false)
    emit('saved')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="isEdit ? `编辑第 ${form.no} 集` : '新建分集'"
    width="480px"
    @update:model-value="emit('update:visible', $event)"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="76px">
      <el-form-item label="集号" prop="no" v-if="!isEdit">
        <el-input-number v-model="form.no" :min="1" :max="9999" />
        <span class="hint">建好后不能改集号</span>
      </el-form-item>
      <el-form-item label="标题">
        <el-input v-model="form.title" maxlength="64" placeholder="可留空，默认第 N 集" />
      </el-form-item>
      <el-form-item label="免费">
        <el-switch v-model="form.free" />
      </el-form-item>
      <el-form-item v-if="!form.free" label="单价" prop="coinPrice">
        <el-input-number v-model="form.coinPrice" :min="1" :step="10" />
        <span class="hint">金币</span>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.hint {
  margin-left: 10px;
  font-size: 12px;
  color: #9aa0aa;
}
</style>