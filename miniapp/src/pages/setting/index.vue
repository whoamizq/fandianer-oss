<template>
  <view class="fd-page setting">
    <view class="profile">
      <view class="profile__avatar">{{ (user.nickname || '我').slice(0, 1) }}</view>
      <view class="profile__info">
        <text class="profile__name">{{ user.nickname || '还没设置昵称' }}</text>
        <text class="profile__role">{{ roleText }}</text>
      </view>
    </view>

    <view class="cells">
      <view class="cell" @tap="goDishList">
        <text class="cell__label">菜谱库</text>
        <text class="cell__value">去管理 ›</text>
      </view>
      <view class="cell" @tap="goFamily">
        <text class="cell__label">我的家</text>
        <text class="cell__value">{{ familyText }} ›</text>
      </view>
      <view class="cell" @tap="goTaste">
        <text class="cell__label">忌口与辣度</text>
        <text class="cell__value">{{ tasteText }} ›</text>
      </view>
      <view class="cell" @tap="aboutRemind">
        <text class="cell__label">点单提醒</text>
        <text class="cell__value">暂未开放 ›</text>
      </view>
    </view>

    <view class="cells">
      <view v-if="canSwitchServer" class="cell" @tap="editServer">
        <text class="cell__label">开发服务器</text>
        <text class="cell__value">{{ getCustomBaseUrl() || '默认地址' }} ›</text>
      </view>
      <view class="cell" @tap="about">
        <text class="cell__label">关于饭点儿</text>
        <text class="cell__value">v0.1.2</text>
      </view>
    </view>

    <view class="fd-btn fd-btn--ghost setting__logout" @tap="logout">退出登录</view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { useUserStore } from '@/stores/user'
import { familyInfo, logout as apiLogout } from '@/api'
import { getCustomBaseUrl } from '@/utils/request'
import { canSwitchServer, editServer } from '@/utils/devServer'

const user = useUserStore()
const familyName = ref('')
const spicyLimit = ref(null)
const avoidCount = ref(0)

const SPICY = ['不辣', '微辣', '中辣', '重辣']

const roleText = computed(() => {
  return { 1: '负责点单', 2: '负责做饭', 3: '点单 + 做饭' }[user.role] || '点单 + 做饭'
})
const familyText = computed(() => familyName.value || '还没建')
// 一眼能看出「辣到哪 + 忌几样」，不用点进去
const tasteText = computed(() => {
  if (spicyLimit.value === null) return '未设置'
  const spicy = SPICY[spicyLimit.value] || '不辣'
  return avoidCount.value ? `${spicy} · 忌 ${avoidCount.value} 样` : spicy
})

onShow(async () => {
  try {
    const info = await familyInfo()
    familyName.value = info.name
    spicyLimit.value = info.spicyLimit == null ? 0 : Number(info.spicyLimit)
    avoidCount.value = String(info.avoidIngredients || '')
      .split(',')
      .filter((s) => s.trim()).length
  } catch (e) {
    familyName.value = ''
    spicyLimit.value = null
  }
})

function goDishList() {
  uni.navigateTo({ url: '/pages/dish/list' })
}

function goFamily() {
  uni.navigateTo({ url: '/pages/family/index' })
}

function goTaste() {
  uni.navigateTo({ url: '/pages/setting/taste' })
}

// 订阅消息需要配置模板并获取用户授权。
function aboutRemind() {
  uni.showModal({
    title: '点单提醒',
    content: '当前版本尚未接入微信订阅消息。',
    showCancel: false,
    confirmText: '知道了'
  })
}

function about() {
  uni.showModal({
    title: '饭点儿 v0.1.2',
    content: '家庭用餐协作工具，支持菜谱管理、点单、共享采购、烹饪计时与每周统计。',
    showCancel: false,
    confirmText: '知道了'
  })
}

function logout() {
  uni.showModal({
    title: '退出登录',
    content: '下次进来要重新授权',
    success: async (res) => {
      if (!res.confirm) return
      // 先告诉后端注销会话，失败也照样清本地，不然卡在登录态出不去
      try {
        await apiLogout()
      } catch (e) {
        // 忽略
      }
      user.logout()
    }
  })
}
</script>

<style lang="scss" scoped>
.profile {
  display: flex;
  align-items: center;
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-lg;

  &__avatar {
    width: 100rpx;
    height: 100rpx;
    border-radius: 50%;
    background: #fff3e8;
    color: $fd-primary;
    font-size: 40rpx;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-right: $fd-gap-md;
  }

  &__name {
    display: block;
    font-size: 32rpx;
    font-weight: 600;
  }

  &__role {
    display: block;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }
}

.cells {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  margin-bottom: $fd-gap-lg;
  overflow: hidden;
}

.cell {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: $fd-gap-md $fd-gap-lg;
  border-bottom: 2rpx solid $fd-line;

  &:last-child {
    border-bottom: none;
  }

  &__label {
    font-size: 28rpx;
  }

  &__value {
    max-width: 62%;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    font-size: 24rpx;
    color: $fd-text-weak;
  }
}

.setting__logout {
  margin-top: $fd-gap-xl;
  color: $fd-text-sub;
}
</style>
