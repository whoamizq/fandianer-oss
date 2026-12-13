import { useUserStore } from '@/stores/user'
import { BASE_URL, canSwitchServer, getCustomBaseUrl, setCustomBaseUrl } from './request'

export { canSwitchServer }

export function editServer() {
  if (!canSwitchServer) return
  uni.showModal({
    title: '开发服务器',
    editable: true,
    placeholderText: '输入可信的服务地址，留空恢复默认',
    content: getCustomBaseUrl(),
    success: ({ confirm, content }) => {
      if (!confirm) return
      const url = String(content || '').trim().replace(/\/+$/, '')
      if (url === getCustomBaseUrl()) return
      if (url && !/^https?:\/\/[a-z0-9.-]+(?::\d{1,5})?$/i.test(url)) {
        uni.showToast({ title: '请输入 HTTP 或 HTTPS 根地址', icon: 'none' })
        return
      }
      // 不向候选服务器发送当前令牌。允许离线时恢复默认配置。
      if (!url) return switchServer('')
      uni.showLoading({ title: '检查连接', mask: true })
      uni.request({
        url: url + '/api/app/auth/me',
        timeout: 8000,
        success: ({ statusCode, data }) => {
          uni.hideLoading()
          if (statusCode === 401 || (statusCode === 200 && [0, 401].includes(data?.code))) {
            switchServer(url)
          } else {
            uni.showToast({ title: '未识别到服务接口', icon: 'none' })
          }
        },
        fail: () => {
          uni.hideLoading()
          uni.showToast({ title: '连接失败，已保留原地址', icon: 'none' })
        }
      })
    }
  })
}

function switchServer(url) {
  uni.showModal({
    title: '切换后需重新登录',
    content: url || BASE_URL || '恢复默认代理地址',
    success: ({ confirm }) => {
      if (!confirm) return
      setCustomBaseUrl(url)
      useUserStore().logout()
    }
  })
}
