import { beforeEach, describe, expect, it, vi } from 'vitest'

const rawPut = vi.fn()
const episodeTicket = vi.fn()
const episodeUploaded = vi.fn()

vi.mock('../../api/http', () => ({ rawPut: (...args: unknown[]) => rawPut(...args) }))
vi.mock('../../api/admin', () => ({
  episodeTicket: (...args: unknown[]) => episodeTicket(...args),
  episodeUploaded: (...args: unknown[]) => episodeUploaded(...args)
}))

const { useUploader } = await import('../useUploader')

function makeFile(name: string, size: number) {
  const file = new File(['x'], name, { type: 'video/mp4' })
  Object.defineProperty(file, 'size', { value: size })
  return file
}

describe('useUploader', () => {
  beforeEach(() => {
    rawPut.mockReset()
    episodeTicket.mockReset()
    episodeUploaded.mockReset()
    localStorage.clear()
  })

  it('校验失败不发请求', async () => {
    const u = useUploader()
    const result = await u.uploadEpisode(1, makeFile('a.mov', 10))
    expect(result).toBeNull()
    expect(u.error.value).toContain('mp4')
    expect(episodeTicket).not.toHaveBeenCalled()
  })

  it('正常三步：取凭证 → PUT → 确认', async () => {
    episodeTicket.mockResolvedValue({ key: 'k1', uploadUrl: 'http://s3/k1' })
    rawPut.mockImplementation(async (_url, _file, _type, cb) => cb(100))
    episodeUploaded.mockResolvedValue({ id: 1, status: 0 })

    const u = useUploader()
    const result = await u.uploadEpisode(1, makeFile('a.mp4', 1024))

    expect(episodeTicket).toHaveBeenCalledWith(1, 'video/mp4', 'mp4')
    expect(rawPut).toHaveBeenCalledWith('http://s3/k1', expect.any(File), 'video/mp4', expect.any(Function))
    expect(episodeUploaded).toHaveBeenCalledWith(1, 'k1')
    expect(result).toEqual({ id: 1, status: 0 })
    expect(u.percent.value).toBe(100)
    expect(u.uploading.value).toBe(false)
  })

  it('PUT 失败不确认，并给出错误', async () => {
    episodeTicket.mockResolvedValue({ key: 'k1', uploadUrl: 'http://s3/k1' })
    rawPut.mockRejectedValue(new Error('网络断了'))

    const u = useUploader()
    const result = await u.uploadEpisode(1, makeFile('a.mp4', 1024))

    expect(result).toBeNull()
    expect(episodeUploaded).not.toHaveBeenCalled()
    expect(u.error.value).toBe('网络断了')
    expect(u.uploading.value).toBe(false)
  })

  it('confirmOnly 只重试确认', async () => {
    episodeUploaded.mockResolvedValue({ id: 2, status: 0 })
    const u = useUploader()
    const result = await u.confirmOnly(2, 'k2')
    expect(episodeUploaded).toHaveBeenCalledWith(2, 'k2')
    expect(result).toEqual({ id: 2, status: 0 })
  })
})
