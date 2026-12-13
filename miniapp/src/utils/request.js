/**
 * 统一请求封装
 * - 自动带 token
 * - 统一解包 Result<T>：code === 0 才算成功
 * - 401 清登录态并回登录页
 * - 所有失败都 reject，页面自己决定是弹提示还是走降级
 */

// H5 开发服务器通过 Vite 代理 /api，小程序使用完整地址。
let defaultUrl = 'http://127.0.0.1:8080'
// #ifdef H5
defaultUrl = ''
// #endif
export const BASE_URL = (import.meta.env.VITE_API_BASE_URL || defaultUrl).replace(/\/+$/, '')

const BASE_URL_KEY = 'fd_dev_base_url'
export const canSwitchServer = import.meta.env.DEV && import.meta.env.VITE_USE_MOCK === 'false'
  && import.meta.env.VITE_MOCK_LOGIN !== 'false'
const TOKEN_KEY = canSwitchServer ? 'fd_dev_token' : 'fd_token'

// 仅开发联调时允许覆盖地址，正式构建始终使用构建配置。
export function getCustomBaseUrl() {
  return canSwitchServer ? uni.getStorageSync(BASE_URL_KEY) || '' : ''
}

export function setCustomBaseUrl(url) {
  if (!canSwitchServer) return
  clearToken()
  if (url) uni.setStorageSync(BASE_URL_KEY, url)
  else uni.removeStorageSync(BASE_URL_KEY)
}

function baseUrl() {
  return getCustomBaseUrl() || BASE_URL
}

// 相对路径和服务端本机地址跟随当前 API，保留外部 CDN 和临时文件地址。
export function mediaUrl(url) {
  if (!url) return ''
  const path = String(url).replace(/^https?:\/\/(?:127\.0\.0\.1|localhost)(?::\d+)?(?=\/api\/open\/file\/)/i, '')
  return path.startsWith('/api/open/file/') ? baseUrl() + path : path
}

const LOGIN_PAGE = '/pages/login/index'

// 必须与后端 application.yml 的 sa-token.token-name 一致，写错就一律 401
const TOKEN_HEADER = 'fandianer-token'

export function getToken() {
  return uni.getStorageSync(TOKEN_KEY) || ''
}

export function setToken(token) {
  uni.setStorageSync(TOKEN_KEY, token)
}

export function clearToken() {
  uni.removeStorageSync(TOKEN_KEY)
}

let redirecting = false

/**
 * GET 参数里把 undefined / null / 空串剔掉。
 * 不剔的话 uni.request 会把它们拼成字符串 "undefined"，后端
 * Integer 参数直接 MethodArgumentTypeMismatchException（scope=undefined 踩过）。
 */
function dropEmpty(data) {
  if (!data || typeof data !== 'object') return data
  const out = {}
  Object.keys(data).forEach((k) => {
    const v = data[k]
    if (v === undefined || v === null || v === '') return
    out[k] = v
  })
  return out
}

function toLogin() {
  if (redirecting) return
  redirecting = true
  clearToken()
  uni.reLaunch({
    url: LOGIN_PAGE,
    complete: () => {
      setTimeout(() => {
        redirecting = false
      }, 500)
    }
  })
}

export function request(options) {
  const { url, method = 'GET', data, header = {}, silent = false } = options

  return new Promise((resolve, reject) => {
    const token = getToken()
    uni.request({
      url: baseUrl() + url,
      method,
      data: method === 'GET' ? dropEmpty(data) : data,
      timeout: 15000,
      header: {
        'Content-Type': 'application/json',
        ...(token ? { [TOKEN_HEADER]: token } : {}),
        ...header
      },
      success(res) {
        const { statusCode, data: body } = res

        if (statusCode === 401) {
          toLogin()
          reject(new Error('登录已过期'))
          return
        }

        if (statusCode !== 200) {
          const msg = `服务没响应（${statusCode}）`
          if (!silent) uni.showToast({ title: msg, icon: 'none' })
          reject(new Error(msg))
          return
        }

        // 后端统一返回 { code, msg, data }
        if (!body || typeof body !== 'object') {
          reject(new Error('返回格式不对'))
          return
        }

        if (body.code === 0) {
          resolve(body.data)
          return
        }

        if (body.code === 401 || body.code === 1001) {
          toLogin()
          reject(new Error('登录已过期'))
          return
        }

        if (!silent) {
          uni.showToast({ title: body.msg || '没成功，待会儿再试', icon: 'none' })
        }
        reject(Object.assign(new Error(body.msg || '请求失败'), { code: body.code }))
      },
      fail(err) {
        if (!silent) {
          uni.showToast({ title: '没连上，待会儿再试', icon: 'none' })
        }
        reject(err)
      }
    })
  })
}

export const get = (url, data, options = {}) => request({ url, method: 'GET', data, ...options })
export const post = (url, data, options = {}) => request({ url, method: 'POST', data, ...options })

/**
 * 上传文件。uni.uploadFile 不走上面的 request，字段名、响应体都要单独处理。
 * 返回 { key, url, size }，url 可直接塞进 <image src>。
 */
export function uploadFile(filePath, bizType = 'dish') {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: baseUrl() + '/api/app/file/upload',
      filePath,
      name: 'file',
      formData: { bizType },
      header: { [TOKEN_HEADER]: getToken() },
      success(res) {
        let body
        try {
          body = JSON.parse(res.data)
        } catch (e) {
          uni.showToast({ title: '上传返回格式不对', icon: 'none' })
          reject(e)
          return
        }
        if (body.code === 0) {
          resolve(body.data)
          return
        }
        if (body.code === 401) {
          toLogin()
        } else {
          uni.showToast({ title: body.msg || '图片没传上去', icon: 'none' })
        }
        reject(new Error(body.msg || '上传失败'))
      },
      fail(err) {
        uni.showToast({ title: '图片没传上去', icon: 'none' })
        reject(err)
      }
    })
  })
}
