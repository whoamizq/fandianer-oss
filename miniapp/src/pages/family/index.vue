<template>
  <view class="fd-page family">
    <!-- 已在一个家里 -->
    <template v-if="info">
      <view class="card card--invite">
        <text class="card__label">家庭邀请码</text>
        <text class="invite__code">{{ info.inviteCode }}</text>
        <text class="card__tip">{{ info.inviteExpired ? '邀请码已过期，点下面重新生成' : `有效期到 ${dateText(info.inviteExpireTime)}` }}</text>
        <view class="invite__actions">
          <view class="fd-btn fd-btn--ghost invite__btn" @tap="copyCode">复制</view>
          <view class="fd-btn fd-btn--ghost invite__btn" @tap="refreshCode">换一个</view>
        </view>
      </view>

      <view class="card">
        <text class="card__label">{{ info.name }}</text>
        <view v-for="m in info.members" :key="m.id" class="member">
          <view class="member__avatar">{{ (m.nickname || '?').slice(0, 1) }}</view>
          <view class="member__info">
            <text class="member__name">{{ m.nickname }}{{ m.me ? '（我）' : '' }}</text>
            <text class="member__role">{{ m.roleText }}</text>
          </view>
        </view>
        <text v-if="info.members.length < 2" class="card__tip">可通过邀请码再邀请 1 名成员</text>
      </view>

      <view class="fd-btn family__btn" @tap="goHome">进去看看</view>
    </template>

    <!-- 还没有家：创建 或 加入 -->
    <template v-else>
      <view class="hero">
        <text class="hero__icon">🏠</text>
        <text class="hero__title">设置家庭</text>
        <text class="hero__sub">创建家庭或输入邀请码加入已有家庭</text>
      </view>

      <view class="card">
        <text class="card__label">创建家庭</text>
        <input v-model="familyName" class="input" placeholder="输入家庭名称，例如示例厨房" :maxlength="20" />
        <view class="fd-btn family__btn" @tap="doCreate">{{ creating ? '正在建…' : '创建并生成邀请码' }}</view>
      </view>

      <view class="card">
        <text class="card__label">加入已有家庭</text>
        <input v-model="code" class="input input--code" placeholder="输入 6 位邀请码" :maxlength="6" />
        <view class="fd-btn fd-btn--ghost family__btn" @tap="doJoin">{{ joining ? '正在加入…' : '加入这个家' }}</view>
      </view>
    </template>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { familyInfo, familyCreate, familyJoin, familyInvite } from '@/api'
import { useUserStore } from '@/stores/user'
import { deferNav } from '@/utils/nav'

const userStore = useUserStore()
const info = ref(null)
const familyName = ref('')
const code = ref('')
const creating = ref(false)
const joining = ref(false)

onShow(load)

async function load() {
  if (!userStore.isLogin) {
    deferNav('reLaunch', '/pages/login/index')
    return
  }
  try {
    info.value = await familyInfo()
    userStore.hasFamily = true
    userStore.familyId = info.value.id
  } catch (e) {
    // 没家的时候接口会报错，这里当成「还没建」处理
    info.value = null
  }
}

async function doCreate() {
  if (creating.value) return
  creating.value = true
  try {
    info.value = await familyCreate(familyName.value || '我家的厨房')
    userStore.hasFamily = true
    userStore.familyId = info.value.id
  } catch (e) {
    // request 层已提示
  } finally {
    creating.value = false
  }
}

async function doJoin() {
  const c = (code.value || '').trim().toUpperCase()
  if (c.length < 4) {
    uni.showToast({ title: '邀请码还没填完', icon: 'none' })
    return
  }
  if (joining.value) return
  joining.value = true
  try {
    info.value = await familyJoin(c)
    userStore.hasFamily = true
    userStore.familyId = info.value.id
    uni.showToast({ title: '进家门了', icon: 'none' })
  } catch (e) {
    // request 层已提示
  } finally {
    joining.value = false
  }
}

async function refreshCode() {
  try {
    info.value = await familyInvite()
  } catch (e) {
    // request 层已提示
  }
}

function copyCode() {
  if (!info.value) return
  uni.setClipboardData({
    data: info.value.inviteCode,
    success: () => uni.showToast({ title: '邀请码已复制', icon: 'none' })
  })
}

function dateText(t) {
  if (!t) return '长期'
  return String(t).replace('T', ' ').slice(0, 10)
}

function goHome() {
  uni.switchTab({ url: '/pages/home/index' })
}
</script>

<style lang="scss" scoped>
.family {
  padding-top: $fd-gap-xl;

  &__btn {
    margin-top: $fd-gap-lg;
  }
}

.hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: $fd-gap-lg 0 $fd-gap-xl;

  &__icon {
    font-size: 96rpx;
  }

  &__title {
    font-size: 40rpx;
    font-weight: 600;
    margin-top: $fd-gap-sm;
  }

  &__sub {
    font-size: 24rpx;
    color: $fd-text-sub;
    margin-top: $fd-gap-xs;
  }
}

.card {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-lg;

  &__label {
    display: block;
    font-size: 28rpx;
    font-weight: 600;
    margin-bottom: $fd-gap-md;
  }

  &__tip {
    display: block;
    font-size: 22rpx;
    color: $fd-text-weak;
    line-height: 1.6;
    margin-top: $fd-gap-sm;
  }

  &--invite {
    text-align: center;
  }
}

.invite {
  &__code {
    display: block;
    font-size: 72rpx;
    font-weight: 600;
    letter-spacing: 12rpx;
    color: $fd-primary;
    margin: $fd-gap-sm 0;
  }

  &__actions {
    display: flex;
    gap: $fd-gap-md;
    margin-top: $fd-gap-md;
  }

  &__btn {
    flex: 1;
    height: 72rpx;
    line-height: 72rpx;
    font-size: 26rpx;
    padding: 0;
  }
}

.input {
  height: 88rpx;
  background: $fd-bg;
  border-radius: $fd-radius-btn;
  padding: 0 $fd-gap-md;
  font-size: 28rpx;

  &--code {
    text-align: center;
    letter-spacing: 8rpx;
    font-size: 34rpx;
  }
}

.member {
  display: flex;
  align-items: center;
  padding: $fd-gap-sm 0;

  &__avatar {
    width: 72rpx;
    height: 72rpx;
    border-radius: 50%;
    background: rgba(255, 122, 69, 0.12);
    color: $fd-primary;
    font-size: 28rpx;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-right: $fd-gap-md;
  }

  &__info {
    display: flex;
    flex-direction: column;
  }

  &__name {
    font-size: 28rpx;
  }

  &__role {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }
}
</style>
