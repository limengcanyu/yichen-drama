import { ref } from 'vue'
import { rawPut } from '../api/http'
import { episodeTicket, episodeUploaded } from '../api/admin'
import { checkVideoFile } from '../utils/format'

/** 上传三步：校验 → 取凭证 → PUT（带进度）→ 确认。PUT 失败不确认，确认失败可单独重试。 */
export function useUploader() {
  const uploading = ref(false)
  const percent = ref(0)
  const error = ref('')

  async function uploadEpisode(episodeId: number, file: File) {
    const checked = checkVideoFile(file)
    if (!checked.ok) {
      error.value = checked.message ?? '文件不合法'
      return null
    }
    uploading.value = true
    percent.value = 0
    error.value = ''
    let key = ''
    try {
      const ticket = await episodeTicket(episodeId, file.type || 'video/mp4', checked.ext ?? 'mp4')
      key = ticket.key
      await rawPut(ticket.uploadUrl, file, file.type || 'video/mp4', (p) => {
        percent.value = p
      })
      percent.value = 100
      const result = await episodeUploaded(episodeId, key)
      return result
    } catch (e) {
      error.value = (e as Error).message || '上传失败，请重试'
      return null
    } finally {
      uploading.value = false
    }
  }

  /** PUT 成功但确认失败时，只重试确认，不用再传一遍文件。 */
  async function confirmOnly(episodeId: number, key: string) {
    error.value = ''
    try {
      return await episodeUploaded(episodeId, key)
    } catch (e) {
      error.value = (e as Error).message || '确认上传失败'
      return null
    }
  }

  return { uploading, percent, error, uploadEpisode, confirmOnly }
}