<template>
  <view class="fd-page manual">
    <text class="lead">忘了点结束？填个大概总时长就行。补录会标上「补录」，阶段按 3 : 5 : 2 摊开，不进你的平均分——不然一次瞎填会把所有均值带偏。</text>

    <view v-if="!loading && !list.length" class="empty">
      <text class="empty__big">最近 7 天没有要补的</text>
      <text class="empty__sub">每道菜都有记录，挺好</text>
    </view>

    <view v-for="g in groups" :key="g.key" class="group">
      <text class="group__head">{{ g.title }}</text>
      <view
        v-for="c in g.items"
        :key="c.orderDishId"
        class="row"
        :class="{ 'row--on': sel && sel.orderDishId === c.orderDishId }"
        @tap="select(c)"
      >
        <view class="row__main">
          <text class="row__name">{{ c.name }}</text>
          <text class="row__sub">{{ tagOf(c) }}</text>
        </view>
        <view class="row__dot" :class="{ 'row__dot--on': sel && sel.orderDishId === c.orderDishId }" />
      </view>
    </view>

    <!-- 选好菜之后才出现的时长区，固定在底部，不来回跳 -->
    <view v-if="sel" class="sheet">
      <view class="sheet__head">
        <text class="sheet__name">{{ sel.name }}</text>
        <text class="sheet__close" @tap="sel = null">算了</text>
      </view>
      <view class="chips">
        <view
          v-for="m in QUICK"
          :key="m"
          class="chip"
          :class="{ 'chip--on': minutes === m }"
          @tap="minutes = m"
        >{{ m }} 分钟</view>
      </view>
      <view class="stepper">
        <view class="stepper__btn" @tap="step(-5)">−</view>
        <view class="stepper__input">
          <input v-model="minutes" type="number" class="stepper__num" />
          <text class="stepper__unit">分钟</text>
        </view>
        <view class="stepper__btn" @tap="step(5)">＋</view>
      </view>
      <view class="fd-btn" :class="{ 'is-busy': saving }" @tap="submit">
        {{ saving ? '正在记…' : '就按这个记' }}
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { cookManualCandidates, cookManual } from '@/api'

const QUICK = [20, 30, 45, 60, 90]
const DAYS = 7

const list = ref([])
const loading = ref(true)
const sel = ref(null)
const minutes = ref(30)
const saving = ref(false)

const WD = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

// 按「哪天那顿」分组，比一串平铺的菜名好认——补录时人回想的是「前天晚饭」
const groups = computed(() => {
  const map = new Map()
  list.value.forEach((c) => {
    const key = `${c.orderDate}-${c.mealType}-${c.round || 1}`
    if (!map.has(key)) {
      map.set(key, { key, title: `${dayText(c.orderDate)} · ${c.mealTypeText}${c.round > 1 ? ` 第${c.round}顿` : ''}`, items: [] })
    }
    map.get(key).items.push(c)
  })
  return [...map.values()]
})

function dayText(d) {
  const dt = new Date(`${d}T00:00:00`)
  return `${dt.getMonth() + 1}月${dt.getDate()}日 ${WD[dt.getDay()]}`
}

function tagOf(c) {
  if (c.sessionStatus === 1 || c.sessionStatus === 2 || c.sessionStatus === 3) {
    return '还在计时，没点结束'
  }
  if (!c.orderStatus) return '没接单，应该也没点开始'
  return '没点开始，也没记录'
}

async function load() {
  loading.value = true
  try {
    list.value = (await cookManualCandidates(DAYS)) || []
  } catch (e) {
    list.value = []
  } finally {
    loading.value = false
  }
}

onLoad(load)

function select(c) {
  sel.value = c
  minutes.value = 30
}

function step(d) {
  const n = Number(minutes.value || 0) + d
  minutes.value = Math.min(600, Math.max(1, n))
}

async function submit() {
  if (saving.value || !sel.value) return
  const m = Number(minutes.value)
  if (!m || m < 1) {
    uni.showToast({ title: '至少 1 分钟', icon: 'none' })
    return
  }
  if (m > 600) {
    uni.showToast({ title: '超过 10 小时了，是不是填错了', icon: 'none' })
    return
  }
  saving.value = true
  try {
    await cookManual({ orderDishId: sel.value.orderDishId, totalSeconds: Math.round(m * 60) })
    uni.showToast({ title: '补上了', icon: 'none' })
    sel.value = null
    await load()
  } catch (e) {
    // request 层已提示
  } finally {
    saving.value = false
  }
}
</script>

<style lang="scss" scoped>
.manual {
  padding-bottom: 420rpx;
}

.lead {
  display: block;
  font-size: 23rpx;
  line-height: 1.8;
  color: $fd-text-sub;
  margin-bottom: $fd-gap-lg;
}

.empty {
  padding: $fd-gap-xl 0;
  text-align: center;

  &__big {
    display: block;
    font-size: 30rpx;
    font-weight: 600;
  }

  &__sub {
    display: block;
    font-size: 23rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-xs;
  }
}

.group {
  margin-bottom: $fd-gap-lg;

  &__head {
    display: block;
    font-size: 23rpx;
    color: $fd-text-sub;
    margin-bottom: $fd-gap-sm;
  }
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-md $fd-gap-lg;
  margin-bottom: $fd-gap-sm;
  border: 2rpx solid transparent;

  &--on {
    border-color: $fd-primary;
  }

  &__name {
    display: block;
    font-size: 28rpx;
  }

  &__sub {
    display: block;
    font-size: 21rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }

  &__dot {
    width: 32rpx;
    height: 32rpx;
    border-radius: 50%;
    border: 2rpx solid #ddd;

    &--on {
      border-color: $fd-primary;
      background: $fd-primary;
      box-shadow: inset 0 0 0 6rpx #fff;
    }
  }
}

.sheet {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  background: #fff;
  border-radius: 28rpx 28rpx 0 0;
  box-shadow: 0 -8rpx 30rpx rgba(0, 0, 0, 0.08);
  padding: $fd-gap-lg $fd-gap-lg calc(#{$fd-gap-xl} + env(safe-area-inset-bottom));

  &__head {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    margin-bottom: $fd-gap-md;
  }

  &__name {
    font-size: 30rpx;
    font-weight: 600;
  }

  &__close {
    font-size: 24rpx;
    color: $fd-text-weak;
  }
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: $fd-gap-sm;
  margin-bottom: $fd-gap-md;
}

.chip {
  padding: 12rpx 26rpx;
  border-radius: $fd-radius-tag;
  background: #f6f3ef;
  font-size: 25rpx;
  color: $fd-text-sub;

  &--on {
    background: $fd-primary;
    color: #fff;
  }
}

.stepper {
  display: flex;
  align-items: center;
  gap: $fd-gap-md;
  margin-bottom: $fd-gap-lg;

  &__btn {
    width: 64rpx;
    height: 64rpx;
    border-radius: 50%;
    background: #f6f3ef;
    font-size: 34rpx;
    display: flex;
    align-items: center;
    justify-content: center;
  }

  &__input {
    flex: 1;
    display: flex;
    align-items: baseline;
    justify-content: center;
    gap: 8rpx;
  }

  &__num {
    width: 140rpx;
    font-size: 40rpx;
    font-weight: 700;
    color: $fd-primary;
    text-align: center;
  }

  &__unit {
    font-size: 23rpx;
    color: $fd-text-weak;
  }
}

.fd-btn.is-busy {
  opacity: 0.6;
}
</style>
