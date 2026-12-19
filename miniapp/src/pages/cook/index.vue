<template>
  <view class="cook" :style="{ paddingTop: statusBarHeight + 'px' }">
    <!-- 顶部 -->
    <view class="cook__nav">
      <text class="cook__back" @tap="goBack">←</text>
      <text class="cook__dish">{{ title || '做饭' }}</text>
      <text class="cook__count">{{ notStarted ? '未开始' : `${stageIndex + 1}/3` }}</text>
    </view>

    <!-- 没活干 -->
    <view v-if="empty" class="cook__empty">
      <text class="cook__empty-icon">🍳</text>
      <text class="cook__empty-text">今天没有要做</text>
      <text class="cook__empty-sub">等有人点单，或者自己去点一道</text>
      <view class="cook__empty-btn" @tap="goHome">去点一餐</view>
    </view>

    <view v-else-if="loadFailed" class="cook__empty">
      <text class="cook__empty-text">无法读取制作进度</text>
      <view class="cook__empty-btn" @tap="boot">重新加载</view>
    </view>
    <template v-else-if="loaded">
      <text class="cook__meta">{{ metaText }}</text>

      <!-- 整顿计时：一条时间线，不按菜分开算 -->
      <view class="cook__stage">
        <text class="cook__stage-name">{{ stageName }}</text>
        <text class="cook__timer">{{ timerText }}</text>
        <text v-if="paused" class="cook__paused">已暂停</text>
        <text v-else-if="notStarted" class="cook__paused">{{ busy ? '正在开始计时' : '计时未启动，点击重试' }}</text>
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

      <!-- 这一顿的菜：炒好一道点一下，只是进度，不影响计时 -->
      <view class="dishes">
        <text class="dishes__head">这 {{ dishes.length }} 道 · 炒好一道点一下</text>
        <view
          v-for="d in dishes"
          :key="d.orderDishId"
          class="dishes__row"
          :class="{ 'dishes__row--done': d.done, 'dishes__row--off': notStarted }"
          @tap="toggleDish(d)"
        >
          <view class="dishes__check" :class="{ 'dishes__check--on': d.done }">{{ d.done ? '✓' : '' }}</view>
          <text class="dishes__name">{{ d.name }}</text>
          <text class="dishes__time">{{ d.estimateMinutes ? d.estimateMinutes + ' 分' : '' }}</text>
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
import { cookDetailByOrder, cookStart, cookStage, cookPause, cookResume, cookFinish, cookDishDone } from '@/api'

// 后端 stageType：1 备菜 2 烹饪 3 收尾 4 完成
const STAGE_NAMES = ['备菜', '烹饪', '收尾']

const statusBarHeight = ref(20)
const orderId = ref(0)
const sessionId = ref(0)
const title = ref('')
const metaText = ref('')
const dishes = ref([])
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
const loadFailed = ref(false)
let hidden = false
let leaving = false
let pauseRequest = null

const notStarted = computed(() => stageType.value === 0)
const stageIndex = computed(() => (stageType.value >= 1 ? Math.min(stageType.value, 3) - 1 : 0))
const stageName = computed(() =>
  notStarted.value ? '准备中' : STAGE_NAMES[stageIndex.value] || '完成'
)
const mainText = computed(() => {
  if (notStarted.value) return '开始做饭'
  if (stageType.value >= 3) return '完成'
  return stageType.value === 1 ? '备好了，下锅' : '炒好了，收尾'
})

const elapsedSeconds = computed(() => {
  if (notStarted.value || paused.value || !syncedAt.value) return syncedElapsed.value
  return syncedElapsed.value + Math.floor((nowTs.value - syncedAt.value) / 1000)
})

const timerText = computed(() => {
  const s = Math.max(0, elapsedSeconds.value)
  const m = Math.floor(s / 60)
  return `${String(m).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`
})

onLoad((q) => {
  statusBarHeight.value = uni.getStorageSync('statusBarHeight') || 20
  orderId.value = Number(q.orderId)
  if (!orderId.value) {
    empty.value = true
    return
  }
  boot()
})

onShow(() => {
  hidden = false
  startTick()
  if (loaded.value && !leaving) boot()
})

function onLeave() {
  hidden = true
  stopTick()
  autoPause()
}

onHide(onLeave)
onUnmounted(onLeave)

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

// 指定订单加载失败时保留重试入口，避免误启动另一笔订单。
async function boot() {
  if (pauseRequest) await pauseRequest
  if (busy.value || hidden || leaving) return
  loadFailed.value = false
  busy.value = true
  const vo = await safe(() => cookDetailByOrder(orderId.value))
  if (vo) apply(vo)
  else loadFailed.value = true
  busy.value = false
  if (hidden && vo && !empty.value) return autoPause()
  if (!vo || empty.value || leaving) return
  if (notStarted.value) return start()
  if (vo.paused && vo.pausedAuto) {
    await togglePause()
    if (!paused.value) uni.showToast({ title: '已恢复计时', icon: 'none' })
  }
}

// 等待暂停请求完成后再恢复，避免快速切回前台时读到旧状态。
function autoPause() {
  if (pauseRequest) return pauseRequest
  if (leaving || busy.value || notStarted.value || paused.value || !sessionId.value) return
  pauseRequest = safe(() => cookPause(sessionId.value, true)).then(vo => {
    if (vo) apply(vo)
    pauseRequest = null
    return vo
  })
  return pauseRequest
}

/** 把服务端返回的这一顿铺到界面上 */
function apply(vo) {
  if (![0, 1, 2, 3].includes(vo.status) || Number(vo.orderId) !== orderId.value) {
    empty.value = true
    loaded.value = false
    return
  }
  sessionId.value = vo.id || 0
  title.value = vo.title || title.value
  const d = String(vo.orderDate || '')
  const day = d ? `${Number(d.slice(5, 7))}/${Number(d.slice(8, 10))}` : ''
  const round = vo.round > 1 ? ` 第${vo.round}顿` : ''
  metaText.value = [day, vo.mealTypeText, round].filter(Boolean).join(' · ')
  dishes.value = vo.dishes || []
  paused.value = !!vo.paused

  stageType.value = vo.currentStageType || vo.status
  syncedElapsed.value = vo.elapsedSeconds || 0
  syncedAt.value = Date.now()
  nowTs.value = syncedAt.value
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
  apply(vo)
  if (hidden) autoPause()
}

async function start() {
  if (busy.value) return
  busy.value = true
  const vo = await safe(() => cookStart(orderId.value))
  busy.value = false
  if (!vo) return
  // #ifdef MP-WEIXIN
  uni.vibrateShort({ type: 'medium' })
  // #endif
  apply(vo)
  if (hidden) autoPause()
}

async function togglePause() {
  if (busy.value || !sessionId.value) return
  busy.value = true
  const vo = await safe(() => paused.value ? cookResume(sessionId.value) : cookPause(sessionId.value, false))
  busy.value = false
  if (vo) apply(vo)
  if (hidden) autoPause()
}

/** 炒好一道：只打勾，不影响整顿的计时 */
async function toggleDish(d) {
  if (notStarted.value || busy.value || !sessionId.value) {
    if (notStarted.value) uni.showToast({ title: '先点开始做饭', icon: 'none' })
    return
  }
  busy.value = true
  const next = !d.done
  const vo = await safe(() => cookDishDone({ orderId: orderId.value, orderDishId: d.orderDishId, done: next }))
  busy.value = false
  if (hidden) autoPause()
  if (!vo) return
  dishes.value = vo.dishes || dishes.value
  // #ifdef MP-WEIXIN
  if (next) uni.vibrateShort({ type: 'light' })
  // #endif
}

async function finish() {
  busy.value = true
  leaving = true
  const vo = await safe(() => cookFinish(sessionId.value))
  busy.value = false
  if (!vo) {
    leaving = false
    return
  }
  stopTick()
  // #ifdef MP-WEIXIN
  uni.vibrateShort({ type: 'heavy' })
  // #endif
  const total = vo.totalSeconds || vo.elapsedSeconds || 0
  uni.redirectTo({
    url: `/pages/cook/finish?orderId=${vo.orderId || orderId.value}&sessionId=${vo.id || sessionId.value}&total=${total}&title=${encodeURIComponent(vo.title || title.value)}`
  })
}

function goBack() {
  const running = !notStarted.value && !paused.value
  uni.showModal({
    title: running ? '离开后自动暂停' : '离开厨房？',
    content: '自动暂停后进入厨房会恢复计时，手动暂停需点击继续。',
    confirmText: running ? '先放着' : '离开',
    cancelText: '继续做',
    async success(res) {
      if (!res.confirm || busy.value) return
      if (running && !await autoPause()) {
        uni.showToast({ title: '暂停失败，请重试', icon: 'none' })
        return
      }
      leaving = true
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
    max-width: 440rpx;
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }

  &__count {
    color: #fff;
    font-size: 24rpx;
    opacity: 0.5;
    width: 60rpx;
    text-align: right;
  }

  &__meta {
    color: rgba(255, 255, 255, 0.45);
    font-size: 22rpx;
    margin-top: -8rpx;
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
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    padding: $fd-gap-xl 0 $fd-gap-md;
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
    margin-top: auto;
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
  margin-bottom: $fd-gap-md;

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

/* 这一顿的菜清单 */
.dishes {
  width: 80%;
  margin-bottom: $fd-gap-lg;

  &__head {
    display: block;
    color: rgba(255, 255, 255, 0.35);
    font-size: 20rpx;
    margin-bottom: $fd-gap-xs;
  }

  &__row {
    display: flex;
    align-items: center;
    padding: 18rpx 24rpx;
    border-radius: $fd-radius-btn;
    background: rgba(255, 255, 255, 0.06);
    margin-bottom: 12rpx;

    &--done {
      background: rgba(52, 199, 89, 0.16);
    }

    &--off {
      opacity: 0.45;
    }
  }

  &__check {
    width: 40rpx;
    height: 40rpx;
    border-radius: 50%;
    border: 2rpx solid rgba(255, 255, 255, 0.35);
    margin-right: $fd-gap-sm;
    flex-shrink: 0;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 22rpx;
    color: #fff;

    &--on {
      border-color: $fd-success;
      background: $fd-success;
    }
  }

  &__name {
    flex: 1;
    color: #fff;
    font-size: 28rpx;
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }

  &__time {
    color: rgba(255, 255, 255, 0.35);
    font-size: 20rpx;
    margin-left: $fd-gap-sm;
  }
}
</style>
