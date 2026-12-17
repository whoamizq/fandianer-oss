<template>
  <view class="login">
    <view class="login__brand">
      <text class="login__logo">🍚</text>
      <text class="login__name">饭点儿</text>
      <text class="login__slogan">规划每一餐，共享采购清单</text>
    </view>

    <view class="login__actions">
      <view class="fd-btn" :class="{ 'is-loading': loading }" @tap="handleLogin">
        {{ loading ? '登录中…' : mockMode ? '进入演示' : '微信一键登录' }}
      </view>
      <text class="login__tip">登录后可以创建家庭或通过邀请码加入</text>
    </view>

    <view v-if="canSwitchServer" class="login__mock" @tap="editServer">开发服务器 · {{ serverAddress }}</view>
    <view v-if="mockMode" class="login__mock">{{ USE_MOCK ? '本地示例数据' : '开发环境 · 模拟登录' }}</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { useUserStore } from '@/stores/user'
import { canSwitchServer, editServer } from '@/utils/devServer'
import { USE_MOCK, MOCK_LOGIN, MOCK_LOGIN_CODE } from '@/api'
import { BASE_URL, getCustomBaseUrl } from '@/utils/request'
import { deferNav } from '@/utils/nav'

const userStore = useUserStore()
const loading = ref(false)
const serverAddress = getCustomBaseUrl() || BASE_URL || '默认代理'
const mockMode = USE_MOCK || MOCK_LOGIN

onLoad(async () => {
  // 已经登录过就直接进，避免每次冷启动都停在登录页。
  // 冷启动时本地只有 token，家庭信息要问后端一次，否则会误判「没有家」。
  if (!userStore.isLogin) return
  try {
    await userStore.refresh()
    routeAfterLogin()
  } catch (e) {
    // token 失效，request 层会带回登录页，这里什么都不用做
  }
})

async function handleLogin() {
  if (loading.value) return
  loading.value = true
  try {
    let code = ''
    // #ifdef MP-WEIXIN
    if (mockMode) {
      // 本地联调使用可切换的模拟身份
      code = uni.getStorageSync('fd_mock_code') || MOCK_LOGIN_CODE
    } else {
      const r = await uni.login({ provider: 'weixin' })
      code = r.code
    }
    // #endif
    // #ifndef MP-WEIXIN
    if (!mockMode) throw new Error('微信登录仅支持小程序端')
    code = uni.getStorageSync('fd_mock_code') || MOCK_LOGIN_CODE
    // #endif

    await userStore.login(code)
    routeAfterLogin()
  } catch (e) {
    if (!canSwitchServer) {
      uni.showToast({ title: '登录失败，请重试', icon: 'none' })
      return
    }
    uni.showModal({
      title: '登录失败',
      content: '请检查开发服务器地址和服务状态，或稍后重试。',
      confirmText: '修改地址',
      cancelText: '重试',
      success: ({ confirm, cancel }) => {
        if (confirm) editServer()
        else if (cancel) handleLogin()
      }
    })
  } finally {
    loading.value = false
  }
}

function routeAfterLogin() {
  if (userStore.hasFamily) {
    deferNav('switchTab', '/pages/home/index')
    return
  }
  // 还没建家也没加入，先去建/加入，不然点单没地方落
  deferNav('reLaunch', '/pages/family/index')
}
</script>

<style lang="scss" scoped>
.login {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 200rpx $fd-gap-xl $fd-gap-xl;

  &__brand {
    display: flex;
    flex-direction: column;
    align-items: center;
  }

  &__logo {
    font-size: 140rpx;
    line-height: 1;
    margin-bottom: $fd-gap-md;
  }

  &__name {
    font-size: 56rpx;
    font-weight: 600;
    letter-spacing: 4rpx;
    margin-bottom: $fd-gap-sm;
  }

  &__slogan {
    font-size: 26rpx;
    color: $fd-text-sub;
  }

  &__actions {
    .fd-btn.is-loading {
      opacity: 0.6;
    }
  }

  &__tip {
    display: block;
    margin-top: $fd-gap-md;
    font-size: 22rpx;
    color: $fd-text-weak;
    text-align: center;
    line-height: 1.6;
  }

  &__mock {
    overflow-wrap: anywhere;
    text-align: center;
    font-size: 22rpx;
    color: $fd-warning;
  }
}
</style>
