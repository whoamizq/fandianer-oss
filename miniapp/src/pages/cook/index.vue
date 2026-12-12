<template>
  <view class="cook" :style="{ paddingTop: statusBarHeight + 'px' }">
    <!-- 顶部 -->
    <view class="cook__nav">
      <text class="cook__back" @tap="goBack">←</text>
      <text class="cook__dish">{{ dishName || '做饭' }}</text>
      <text class="cook__count">{{ notStarted ? '未开始' : `${stageIndex + 1}/3` }}</text>
    </view>

    <!-- 没活干 -->
    <view v-if="empty" class="cook__empty">
      <text class="cook__empty-icon">🍳</text>
      <text class="cook__empty-text">今天没有要做</text>
      <text class="cook__empty-sub">等有人点单，或者自己去点一道</text>
      <view class="cook__empty-btn" @tap="goHome">去点一餐</view>
    </view>

    <template v-else>
      <!-- 阶段 -->
      <view class="cook__stage">
        <text class="cook__stage-name">{{ stageName }}</text>
        <text class="cook__timer">{{ timerText }}</text>
        <text v-if="paused" class="cook__paused">已暂停</text>
        <text v-else-if="notStarted" class="cook__paused">按下去开始算时间</text>
      </view>

      <!-- 进度点 -->
      <view class="steps">
        <view v-for="(s, i) in STAGE_NAMES" :key="s" class="steps__item">
          <view
            class="steps__dot"
            :class="{ 'steps__dot--done': i < stageIndex, 'steps__dot--now': i === stageIndex }"
          />
          <text class="steps__label" :class="{ 'steps__label--now': i === stageIndex }">{{ s }}</text>
        </view>
      </view>

      <!-- 主按钮 -->
      <view class="cook__main" :class="{ 'cook__main--busy': busy }" @tap="onMain">
        <text class="cook__main-text">{{ mainText }}</text>
      </view>

      <text v-if="!notStarted" class="cook__pause" @tap="togglePause">{{ paused ? '继续' : '暂停' }}</text>
    </template>
  </view>
</template>

<script setup>
import { ref, computed, onUnmounted } from 'vue'
import { onLoad, onShow, onHide } from '@dcloudio/uni-app'
import { cookTodo, cookDetail, cookStart, cookStage, cookPause, cookResume, cookFinish } from '@/api'

// 后端 stageType：1 备菜 2 烹饪 3 收尾 4 完成
const STAGE_NAMES = ['备菜', '烹饪', '收尾']

const statusBarHeight = ref(20)
const dishName = ref('')
const sessionId = ref(0)
const orderDishId = ref(0)
const stageType = ref(0) // 0 = 还没开始
const paused = ref(false)
const busy = ref(false)
const empty = ref(false)
const loaded = ref(false)

// 计时只认「服务端秒数 + 本地流逝」，绝不在 setInterval 里累加
const syncedElapsed = ref(0)
const syncedAt = ref(0)
const nowTs = ref(Date.now())

let tickTimer = null

const notStarted = computed(() => stageType.value === 0)
const stageIndex = computed(() => (stageType.value >= 1 ? Math.min(stageType.value, 3) - 1 : 0))
const stageName = computed(() =>
  notStarted.value ? '准备开始' : STAGE_NAMES[stageIndex.value] || '完成'
)
const mainText = computed(() => {
  if (notStarted.value) return '开火'
  if (stageType.value >= 3) return '完成'
  return stageType.value === 1 ? '备好了，下锅' : '炒好了，收尾'
})

const elapsedSeconds = computed(() => {
  if (paused.value || !syncedAt.value) return syncedElapsed.value
  return syncedElapsed.value + Math.floor((nowTs.value - syncedAt.value) / 1000)
})

const timerText = computed(() => {
  const s = Math.max(0, elapsedSeconds.value)
  const m = Math.floor(s / 60)
  return `${String(m).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`
})

onLoad((q) => {
  statusBarHeight.value = uni.getStorageSync('statusBarHeight') || 20
  if (q.dishName) dishName.value = decodeURIComponent(q.dishName)
  if (q.sessionId) sessionId.value = Number(q.sessionId)
  boot()
})

onShow(() => {
  startTick()
  // 从后台回来重新对一次时，避免手机睡过去少算
  if (loaded.value && sessionId.value) resync()
})

onHide(() => stopTick())
onUnmounted(() => stopTick())

function startTick() {
  stopTick()
  tickTimer = setInterval(() => {
    nowTs.value = Date.now()
  }, 500)
}

function stopTick() {
  if (tickTimer) {
    clearInterval(tickTimer)
    tickTimer = null
  }
}

async function boot() {
  if (sessionId.value) {
    const vo = await safe(() => cookDetail(sessionId.value))
    if (vo) return apply(vo)
  }
  const list = await safe(() => cookTodo())
  const first = list && list.length ? list[0] : null
  if (!first) {
    empty.value = true
    loaded.value = true
    return
  }
  apply(first)
}

async function resync() {
  const vo = await safe(() => cookDetail(sessionId.value))
  if (vo) apply(vo, true)
}

/** 把服务端返回的会话铺到界面上 */
function apply(vo, keepLocalTimer = false) {
  sessionId.value = vo.id || 0
  orderDishId.value = vo.orderDishId || 0
  dishName.value = vo.dishName || dishName.value
  paused.value = !!vo.paused

  // 待开始 = 还没有任何阶段
  stageType.value = vo.currentStageType || 0
  if (!stageType.value && vo.status === 2) stageType.value = 1

  if (!keepLocalTimer || !syncedAt.value) {
    syncedElapsed.value = vo.elapsedSeconds || 0
    syncedAt.value = Date.now()
    nowTs.value = syncedAt.value
  }
  empty.value = false
  loaded.value = true
}

async function onMain() {
  if (busy.value) return
  if (notStarted.value) return start()

  if (paused.value) {
    uni.showToast({ title: '先点继续', icon: 'none' })
    return
  }

  // #ifdef MP-WEIXIN
  uni.vibrateShort({ type: 'medium' })
  // #endif

  if (stageType.value >= 3) return finish()

  busy.value = true
  const next = stageType.value + 1
  const vo = await safe(() => cookStage(sessionId.value, next))
  busy.value = false
  if (!vo) return
  // 阶段切换点，服务端会把上一段封口，因此直接以它为准重设基准
  stageType.value = vo.currentStageType || next
  apply(vo)
}

async function start() {
  busy.value = true
  const vo = await safe(() => cookStart(orderDishId.value))
  busy.value = false
  if (!vo) return
  // #ifdef MP-WEIXIN
  uni.vibrateShort({ type: 'medium' })
  // #endif
  apply(vo)
}

async function togglePause() {
  if (busy.value) return
  busy.value = true
  if (paused.value) {
    const vo = await safe(() => cookResume(sessionId.value))
    busy.value = false
    if (vo) {
      paused.value = false
      syncedElapsed.value = vo.elapsedSeconds || 0
      syncedAt.value = Date.now()
      nowTs.value = syncedAt.value
    }
  } else {
    const vo = await safe(() => cookPause(sessionId.value))
    busy.value = false
    if (vo) {
      paused.value = true
      syncedElapsed.value = vo.elapsedSeconds || 0
      syncedAt.value = Date.now()
    }
  }
}

async function finish() {
  busy.value = true
  const vo = await safe(() => cookFinish(sessionId.value))
  busy.value = false
  if (!vo) return
  stopTick()
  // #ifdef MP-WEIXIN
  uni.vibrateShort({ type: 'heavy' })
  // #endif
  const total = vo.totalSeconds || vo.elapsedSeconds || 0
  uni.redirectTo({
    url: `/pages/cook/finish?sessionId=${vo.id}&orderId=${vo.orderId || 0}&orderDishId=${orderDishId.value}&dishName=${encodeURIComponent(dishName.value)}&total=${total}`
  })
}

function goBack() {
  uni.showModal({
    title: paused.value ? '离开会暂停计时' : '先暂停再走？',
    content: '回来可以接着算，时间不会丢',
    confirmText: '离开',
    cancelText: '继续做',
    success(res) {
      if (!res.confirm) return
      if (!paused.value && !notStarted.value) togglePause()
      uni.navigateBack()
    }
  })
}

function goHome() {
  uni.switchTab({ url: '/pages/home/index' })
}

// 统一吃掉异常：request 层已经弹过 toast，这里只需要不往下走
async function safe(fn) {
  try {
    return await fn()
  } catch (e) {
    return null
  }
}
</script>

<style lang="scss" scoped>
.cook {
  min-height: 100vh;
  background: $fd-immersive-bg;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-bottom: $fd-gap-xl;

  &__nav {
    width: 100%;
    height: 88rpx;
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 0 $fd-gap-lg;
  }

  &__back {
    color: #fff;
    font-size: 40rpx;
    width: 60rpx;
  }

  &__dish {
    color: #fff;
    font-size: 28rpx;
    opacity: 0.85;
  }

  &__count {
    color: #fff;
    font-size: 24rpx;
    opacity: 0.5;
    width: 60rpx;
    text-align: right;
  }

  &__empty {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;

    &-icon {
      font-size: 96rpx;
      opacity: 0.6;
    }

    &-text {
      color: #fff;
      font-size: 34rpx;
      margin-top: $fd-gap-md;
    }

    &-sub {
      color: rgba(255, 255, 255, 0.45);
      font-size: 24rpx;
      margin-top: $fd-gap-sm;
    }

    &-btn {
      margin-top: $fd-gap-xl;
      padding: 20rpx 56rpx;
      border-radius: 999rpx;
      background: $fd-primary;
      color: #fff;
      font-size: 28rpx;
    }
  }

  &__stage {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
  }

  &__stage-name {
    color: #fff;
    font-size: 34rpx;
    letter-spacing: 12rpx;
    opacity: 0.7;
  }

  &__timer {
    color: $fd-immersive-num;
    font-size: 120rpx;
    font-weight: 300;
    margin-top: $fd-gap-lg;
    font-variant-numeric: tabular-nums;
    letter-spacing: 2rpx;
  }

  &__paused {
    color: $fd-warning;
    font-size: 24rpx;
    margin-top: $fd-gap-sm;
  }

  &__main {
    width: 80%;
    height: 160rpx;
    border-radius: 32rpx;
    background: $fd-primary;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-bottom: $fd-gap-lg;

    &:active {
      background: $fd-primary-dark;
    }

    &--busy {
      opacity: 0.6;
    }
  }

  &__main-text {
    color: #fff;
    font-size: 40rpx;
    letter-spacing: 8rpx;
  }

  &__pause {
    color: rgba(255, 255, 255, 0.6);
    font-size: 26rpx;
  }
}

.steps {
  display: flex;
  justify-content: center;
  gap: 80rpx;
  margin-bottom: 60rpx;

  &__item {
    display: flex;
    flex-direction: column;
    align-items: center;
  }

  &__dot {
    width: 16rpx;
    height: 16rpx;
    border-radius: 50%;
    background: rgba(255, 255, 255, 0.2);
    margin-bottom: $fd-gap-sm;

    &--done {
      background: $fd-immersive-num;
    }

    &--now {
      width: 24rpx;
      height: 24rpx;
      background: $fd-primary;
    }
  }

  &__label {
    color: rgba(255, 255, 255, 0.35);
    font-size: 22rpx;

    &--now {
      color: #fff;
    }
  }
}
</style>
