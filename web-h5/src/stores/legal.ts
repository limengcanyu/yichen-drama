import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { LEGAL_VERSION } from '../content/legal'

const KEY = 'yc.legal.accepted'

function readAccepted(): string {
  try {
    return localStorage.getItem(KEY) ?? ''
  } catch {
    // 隐私模式或存储被禁用：当作未同意，宁严不宽
    return ''
  }
}

/**
 * 协议同意状态。只记版本号，不记时间戳——
 * 比对的是「同意过的版本」与「当前版本」，改条款就自动要求重同意。
 */
export const useLegalStore = defineStore('legal', () => {
  const acceptedVersion = ref<string>(readAccepted())
  const accepted = computed(() => acceptedVersion.value === LEGAL_VERSION)

  function accept() {
    acceptedVersion.value = LEGAL_VERSION
    try {
      localStorage.setItem(KEY, LEGAL_VERSION)
    } catch {
      // 写不进去就只在内存生效：本次可用，下次打开还会问
    }
  }

  function reset() {
    acceptedVersion.value = ''
    try {
      localStorage.removeItem(KEY)
    } catch {
      // 忽略
    }
  }

  return { acceptedVersion, accepted, accept, reset }
})