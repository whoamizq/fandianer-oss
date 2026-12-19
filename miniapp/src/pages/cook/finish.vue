<template>
  <view class="fd-page finish">
    <view class="finish__hero">
      <text class="finish__emoji">🍱</text>
      <text class="finish__dish">{{ title }}</text>
      <text class="finish__time">这一顿用了 {{ durationText }}</text>
    </view>

    <!-- 打分按菜来：一餐三道菜好吃程度不一样，混成一个分后面推荐就不准 -->
    <view class="finish__rate">
      <text class="finish__label">逐道评分</text>
      <view v-for="d in dishes" :key="d.orderDishId" class="rate">
        <text class="rate__name">{{ d.name }}</text>
        <view class="stars">
          <text
            v-for="n in 5"
            :key="n"
            class="stars__item"
            :class="{ 'stars__item--on': n <= d.rating }"
            @tap="d.rating = n"
          >★</text>
        </view>
      </view>
    </view>

    <view class="finish__cost">
      <text class="finish__label">这顿花了多少</text>
      <view class="finish__costrow">
        <text class="finish__yuan">¥</text>
        <input
          v-model="cost"
          class="finish__costinput"
          type="digit"
          placeholder="不记也行"
          placeholder-class="finish__ph"
        />
      </view>
      <text class="finish__costhint">大概数就行，记久了能看出一个月买菜花多少</text>

      <!-- 猜金额：只有这单已经记过钱才出现，没记就不打扰 -->
      <view v-if="actualCost > 0" class="finish__guess" @tap="openGuess">
        <text class="finish__guess-text">💰 猜一下这顿多少钱</text>
        <text class="finish__guess-arrow">›</text>
      </view>
    </view>

    <textarea
      v-model="note"
      class="finish__note"
      placeholder="留一句，比如：下次少放点盐"
      placeholder-class="finish__ph"
      :maxlength="100"
    />

    <view class="fd-btn finish__btn" @tap="save">收工打卡</view>
    <text class="finish__hint">打卡后会计入连续天数，日历上亮一个点</text>

    <!-- 猜金额弹层：猜完就揭晓，不存分、不改金额 -->
    <view v-if="guessOpen" class="mask" @tap="closeGuess">
      <view class="guess" @tap.stop>
        <text class="guess__skip" @tap="closeGuess">跳过</text>

        <template v-if="guessPhase === 'guess'">
          <text class="guess__title">猜猜这顿花了多少</text>
          <text class="guess__sub">输入猜测金额后揭晓实际餐费</text>
          <view class="guess__inputrow">
            <text class="guess__yuan">¥</text>
            <input
              v-model="guessInput"
              class="guess__input"
              type="digit"
              :focus="guessFocus"
              placeholder="0"
              placeholder-class="guess__ph"
            />
          </view>
          <view class="fd-btn guess__btn" @tap="reveal">揭晓</view>
        </template>

        <template v-else>
          <text class="guess__title">揭晓</text>
          <view class="guess__result">
            <text class="guess__mine">你猜 {{ money(guessValue) }}</text>
            <text class="guess__actual">实际 {{ money(actualCost) }}</text>
          </view>
          <view class="guess__diffrow">
            <text class="guess__diff" :class="diffClass">{{ diffText }}</text>
            <text class="guess__word">{{ diffWord }}</text>
          </view>
          <view class="fd-btn guess__btn" @tap="closeGuess">收</view>
        </template>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { orderRate, orderCost, orderDetail } from '@/api'

const title = ref('这一顿')
const total = ref(0)
const note = ref('')
const cost = ref('')
const sessionId = ref(0)
const orderId = ref(0)
const saving = ref(false)
// 每道菜一行星星，默认 5 星，和以前「一道菜一次默认满分」的习惯一致
const dishes = ref([])

/* ---------------------------------------------- 猜金额（饭后小游戏） */
// 这单已经记过钱才玩得起来：没金额就没什么可猜的，入口直接不出现
const actualCost = ref(0)
const guessOpen = ref(false)
const guessPhase = ref('guess') // guess 猜 / result 揭晓
const guessInput = ref('')
const guessValue = ref(0)
const guessFocus = ref(false)

/** 38.50 → "38.5"，38 → "38"：不显示没意义的小数尾巴 */
function money(v) {
  const n = Number(v || 0)
  return String(Number(n.toFixed(2)))
}

const guessDiff = computed(() => Math.abs(Math.round(guessValue.value * 100) - Math.round(actualCost.value * 100)) / 100)

const diffText = computed(() =>
  guessDiff.value < 0.01 ? '一分不差' : `差 ${money(guessDiff.value)} 元`
)

// 只用颜色和一句话反馈，不给分数、不给星星，玩完就散
const diffClass = computed(() => {
  if (guessDiff.value <= 5) return 'is-good'
  if (guessDiff.value <= 15) return 'is-fair'
  return 'is-poor'
})

const diffWord = computed(() => {
  if (guessDiff.value < 0.01) return '比价签还准，是不是偷看了'
  if (guessDiff.value <= 2) return '神了，你自己都不敢信吧'
  if (guessDiff.value <= 5) return '很准了，误差可以忽略'
  if (guessDiff.value <= 15) return '差不多，就差一把青菜的钱'
  return '差得有点多，下次你买菜试试'
})

function openGuess() {
  guessPhase.value = 'guess'
  guessInput.value = ''
  guessValue.value = 0
  guessOpen.value = true
  // 等弹层渲染完再抢焦点，否则键盘弹不出来
  setTimeout(() => {
    guessFocus.value = true
  }, 120)
}

function closeGuess() {
  guessFocus.value = false
  guessOpen.value = false
}

function reveal() {
  const n = Number(guessInput.value)
  if (!(n > 0) || !/^\d+(?:\.\d{1,2})?$/.test(String(guessInput.value))) {
    uni.showToast({ title: '请输入正数，最多两位小数', icon: 'none' })
    return
  }
  if (n > 5000) {
    uni.showToast({ title: '一餐没这么贵吧', icon: 'none' })
    return
  }
  guessFocus.value = false
  guessValue.value = n
  guessPhase.value = 'result'
  // #ifdef MP-WEIXIN
  uni.vibrateShort({ type: 'light' })
  // #endif
}

const durationText = computed(() => {
  const m = Math.floor(total.value / 60)
  const s = total.value % 60
  if (!total.value) return '一小会儿'
  return m ? `${m} 分 ${s} 秒` : `${s} 秒`
})

onLoad(async (q) => {
  title.value = decodeURIComponent(q.title || '这一顿')
  total.value = Number(q.total || 0)
  sessionId.value = Number(q.sessionId || 0)
  orderId.value = Number(q.orderId || 0)

  if (!orderId.value) return
  try {
    const o = await orderDetail(orderId.value)
    const active = (o.dishes || []).filter((d) => !d.isReplaced)
    // 已经评过的沿用原分，没评过默认 5 星
    dishes.value = active.map((d) => ({
      orderDishId: d.orderDishId,
      name: d.name,
      rating: d.rating > 0 ? d.rating : 5
    }))
    actualCost.value = Number(o.costAmount || 0)
  } catch (e) {
    // 未读取到订单时隐藏猜金额入口
  }
})

async function save() {
  if (saving.value) return
  if (!orderId.value) {
    uni.showToast({ title: '这一餐对不上单，先去记录页看看', icon: 'none' })
    return
  }
  saving.value = true
  try {
    // 一道一道打；备注写在这顿的每道菜上，记录页按顿展示时只读一次
    for (const d of dishes.value) {
      await orderRate({ orderDishId: d.orderDishId, rating: d.rating, note: note.value })
    }
    // 金额独立提交，记账失败不影响打卡。
    const amount = Number(cost.value)
    if (amount > 0) {
      try {
        await orderCost(orderId.value, amount)
      } catch (e) {
        // 记账失败不提示，下次点单页还能补
      }
    }
    // #ifdef MP-WEIXIN
    uni.vibrateShort({ type: 'light' })
    // #endif
    uni.showToast({ title: '打卡了', icon: 'none' })
    setTimeout(() => uni.switchTab({ url: '/pages/record/index' }), 700)
  } catch (e) {
    // request 层已提示
  } finally {
    saving.value = false
  }
}
</script>

<style lang="scss" scoped>
.finish {
  &__hero {
    display: flex;
    flex-direction: column;
    align-items: center;
    padding: $fd-gap-xl 0;
  }

  &__emoji {
    font-size: 100rpx;
    margin-bottom: $fd-gap-md;
  }

  &__dish {
    font-size: 36rpx;
    font-weight: 600;
  }

  &__time {
    font-size: 26rpx;
    color: $fd-text-sub;
    margin-top: $fd-gap-xs;
  }

  &__rate {
    background: $fd-card;
    border-radius: $fd-radius-card;
    padding: $fd-gap-lg;
    box-shadow: $fd-shadow;
    display: flex;
    flex-direction: column;
    align-items: center;
  }

  &__label {
    font-size: 26rpx;
    color: $fd-text-sub;
    margin-bottom: $fd-gap-sm;
  }

  &__note {
    width: 100%;
    height: 160rpx;
    background: $fd-card;
    border-radius: $fd-radius-btn;
    padding: $fd-gap-md;
    margin-top: $fd-gap-lg;
    font-size: 28rpx;
  }

  &__cost {
    background: $fd-card;
    border-radius: $fd-radius-card;
    padding: $fd-gap-lg;
    box-shadow: $fd-shadow;
    margin-top: $fd-gap-lg;
  }

  &__costrow {
    display: flex;
    align-items: baseline;
    gap: $fd-gap-xs;
    margin-top: $fd-gap-sm;
  }

  &__yuan {
    font-size: 32rpx;
    color: $fd-primary;
  }

  &__costinput {
    flex: 1;
    font-size: 44rpx;
    font-weight: 600;
    color: $fd-text;
  }

  &__costhint {
    display: block;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-xs;
  }

  &__ph {
    color: $fd-text-weak;
  }

  &__btn {
    margin-top: $fd-gap-lg;
  }

  &__hint {
    display: block;
    text-align: center;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-md;
  }

  /* 猜金额入口：一行字，不抢打卡按钮的视觉重心 */
  &__guess {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-top: $fd-gap-md;
    padding: $fd-gap-sm $fd-gap-md;
    background: rgba(255, 122, 69, 0.08);
    border-radius: $fd-radius-tag;
  }

  &__guess-text {
    font-size: 26rpx;
    color: $fd-primary-dark;
  }

  &__guess-arrow {
    font-size: 30rpx;
    color: $fd-primary;
  }
}

/* 每道菜一行：左边菜名，右边星星 */
.rate {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10rpx 0;

  &__name {
    font-size: 26rpx;
    color: $fd-text;
    max-width: 300rpx;
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }
}

/* 弹层 */
.mask {
  position: fixed;
  left: 0;
  right: 0;
  top: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: flex-end;
  z-index: 90;
}

.guess {
  width: 100%;
  background: $fd-card;
  border-radius: $fd-radius-card $fd-radius-card 0 0;
  padding: $fd-gap-xl $fd-gap-lg calc(#{$fd-gap-xl} + env(safe-area-inset-bottom));
  position: relative;

  &__skip {
    position: absolute;
    right: $fd-gap-lg;
    top: $fd-gap-md;
    font-size: 24rpx;
    color: $fd-text-weak;
    padding: 8rpx;
  }

  &__title {
    display: block;
    font-size: 34rpx;
    font-weight: 600;
    text-align: center;
    margin-top: $fd-gap-sm;
  }

  &__sub {
    display: block;
    font-size: 24rpx;
    color: $fd-text-weak;
    text-align: center;
    margin-top: $fd-gap-xs;
  }

  &__inputrow {
    display: flex;
    align-items: baseline;
    justify-content: center;
    gap: 8rpx;
    margin: $fd-gap-lg 0;
  }

  &__yuan {
    font-size: 40rpx;
    color: $fd-primary;
  }

  &__input {
    min-width: 240rpx;
    font-size: 72rpx;
    font-weight: 600;
    text-align: center;
    color: $fd-text;
    border-bottom: 2rpx solid $fd-line;
    padding-bottom: 8rpx;
  }

  &__ph {
    color: $fd-line;
  }

  &__btn {
    margin-top: $fd-gap-sm;
  }

  &__result {
    display: flex;
    flex-direction: column;
    align-items: center;
    margin: $fd-gap-lg 0 $fd-gap-md;
  }

  &__mine {
    font-size: 28rpx;
    color: $fd-text-sub;
  }

  &__actual {
    font-size: 52rpx;
    font-weight: 600;
    margin-top: $fd-gap-xs;
  }

  &__diffrow {
    display: flex;
    flex-direction: column;
    align-items: center;
    margin-bottom: $fd-gap-md;
  }

  &__diff {
    font-size: 28rpx;
    font-weight: 600;

    &.is-good {
      color: $fd-success;
    }
    &.is-fair {
      color: $fd-warning;
    }
    &.is-poor {
      color: $fd-text-sub;
    }
  }

  &__word {
    font-size: 24rpx;
    color: $fd-text-weak;
    margin-top: 8rpx;
  }
}

.stars {
  display: flex;
  gap: $fd-gap-xs;

  &__item {
    font-size: 40rpx;
    color: #e5e5e5;

    &--on {
      color: $fd-primary;
    }
  }
}
</style>
