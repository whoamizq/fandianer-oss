<template>
  <view class="fd-page week">
    <!-- 周切换 -->
    <view class="head">
      <view class="head__arrow" @tap="step(-1)">‹</view>
      <view class="head__mid">
        <text class="head__main">{{ weekTitle }}</text>
        <text class="head__sub">{{ rangeText }}</text>
      </view>
      <view class="head__arrow" :class="{ 'is-off': isThisWeek }" @tap="step(1)">›</view>
    </view>

    <view v-if="loading" class="hint">正在翻这周…</view>

    <view v-else-if="failed" class="hint hint--fail" @tap="load">没读到周报，点这里重试</view>

    <template v-else-if="week">
      <!-- 一周打卡：点哪天亮哪，点了直接去看那天 -->
      <view class="days">
        <view
          v-for="d in week.days"
          :key="d.date"
          class="day"
          :class="{ 'day--on': d.cooked, 'day--today': d.date === today }"
          @tap="jump(d.date)"
        >
          <text class="day__w">{{ weekdayOf(d.date) }}</text>
          <view class="day__ball" />
          <text class="day__d">{{ Number(d.date.slice(8, 10)) }}</text>
        </view>
      </view>

      <!-- 三句话 -->
      <view class="card">
        <text class="card__tag">{{ weekTitle }}的饭</text>
        <text
          v-for="(line, i) in week.sentences"
          :key="i"
          class="line"
          :class="{ 'line--first': i === 0 }"
        >{{ line }}</text>
      </view>

      <!-- 进步 -->
      <view v-if="week.topDish" class="card card--flat">
        <text class="card__tag">最常做</text>
        <view class="top">
          <text class="top__name">{{ week.topDish.name }}</text>
          <text class="top__times">这周做了 {{ week.topDish.count }} 次</text>
        </view>
        <view class="progress">
          <text class="progress__big">{{ improveText }}</text>
          <text class="progress__sub">{{ improveSub }}</text>
        </view>
      </view>

      <!-- 这周花了多少：只统计记过账的顿，没记的不拉低平均 -->
      <view v-if="week.costedMeals" class="card card--money">
        <text class="card__tag">这周买菜</text>
        <view class="money">
          <view class="money__left">
            <text class="money__big">¥{{ week.spendAmount }}</text>
            <text class="money__sub">{{ week.costedMeals }} 顿记了账</text>
          </view>
          <view class="money__right">
            <text class="money__num">¥{{ week.avgCostPerMeal }}</text>
            <text class="money__sub">平均每顿</text>
          </view>
        </view>
      </view>

      <!-- 空周 -->
      <view v-if="!week.cookCount" class="empty-cta">
        <view class="fd-btn" @tap="goHome">去点一餐</view>
        <text class="empty-cta__hint">做过饭的那一周才会有周报</text>
      </view>

      <text class="foot">周报只看已完成且非异常的记录，补录的不算进平均值</text>
    </template>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getStatWeekly } from '@/api'

const WEEK = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

const pad = (n) => String(n).padStart(2, '0')
const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`

const today = ymd(new Date())
const thisMonday = mondayOf(today)

const weekStart = ref(thisMonday)
const week = ref(null)
const loading = ref(false)
const failed = ref(false)

const isThisWeek = computed(() => weekStart.value === thisMonday)

const weekTitle = computed(() => {
  if (isThisWeek.value) return '这周'
  if (weekStart.value === shift(thisMonday, -7)) return '上周'
  return `${md(weekStart.value)}那周`
})

const rangeText = computed(() => `${md(weekStart.value)} – ${md(shift(weekStart.value, 6))}`)

const improveText = computed(() => {
  const v = week.value && week.value.improveMinutes
  if (v === null || v === undefined) return '还差一次'
  if (v > 0) return `快了 ${v} 分钟`
  if (v < 0) return `慢了 ${-v} 分钟`
  return '和第一次一样'
})

const improveSub = computed(() => {
  const v = week.value && week.value.improveMinutes
  if (v === null || v === undefined) return '这道菜才做过一次，下次就能比了'
  return '和第一次做它相比'
})

onLoad((q) => {
  if (q.weekStart) weekStart.value = mondayOf(q.weekStart)
  load()
})

async function load() {
  loading.value = true
  failed.value = false
  try {
    week.value = await getStatWeekly(weekStart.value)
  } catch (e) {
    week.value = null
    failed.value = true
  } finally {
    loading.value = false
  }
}

function step(n) {
  if (n > 0 && isThisWeek.value) return
  weekStart.value = shift(weekStart.value, n * 7)
  week.value = null
  load()
}

// 点某一天：把日期交给记录页，直接落到那天
function jump(date) {
  uni.setStorageSync('fd_pending_record_date', date)
  uni.navigateBack({
    fail: () => uni.switchTab({ url: '/pages/record/index' })
  })
}

function goHome() {
  uni.switchTab({ url: '/pages/home/index' })
}

/* ------------------------------------------------------------ 日期 */

function mondayOf(date) {
  const d = new Date(date + 'T00:00:00')
  const offset = (d.getDay() + 6) % 7 // 周一为 0
  d.setDate(d.getDate() - offset)
  return ymd(d)
}

function shift(date, n) {
  const d = new Date(date + 'T00:00:00')
  d.setDate(d.getDate() + n)
  return ymd(d)
}

function md(date) {
  return `${Number(date.slice(5, 7))}月${Number(date.slice(8, 10))}日`
}

function weekdayOf(date) {
  return WEEK[new Date(date + 'T00:00:00').getDay()]
}
</script>

<style lang="scss" scoped>
.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: $fd-gap-lg;

  &__arrow {
    width: 72rpx;
    height: 72rpx;
    line-height: 64rpx;
    text-align: center;
    font-size: 44rpx;
    color: $fd-text-sub;
    border-radius: 50%;
    background: $fd-card;
    box-shadow: $fd-shadow;

    &.is-off {
      color: #d9d9d9;
      box-shadow: none;
      background: transparent;
    }
  }

  &__mid {
    display: flex;
    flex-direction: column;
    align-items: center;
  }

  &__main {
    font-size: 34rpx;
    font-weight: 600;
  }

  &__sub {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 2rpx;
  }
}

/* 一周打卡点 */
.days {
  display: flex;
  justify-content: space-between;
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-md $fd-gap-sm;
  margin-bottom: $fd-gap-lg;
}

.day {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;

  &__w {
    font-size: 20rpx;
    color: $fd-text-weak;
  }

  &__ball {
    width: 20rpx;
    height: 20rpx;
    border-radius: 50%;
    background: #ededed;
    margin: 10rpx 0;
  }

  &__d {
    font-size: 22rpx;
    color: $fd-text-weak;
  }

  &--on {
    .day__ball {
      background: $fd-primary;
    }

    .day__d {
      color: $fd-text;
    }
  }

  &--today {
    .day__w,
    .day__d {
      color: $fd-primary;
      font-weight: 600;
    }

    .day__ball {
      width: 26rpx;
      height: 26rpx;
      margin: 7rpx 0;
      border: 4rpx solid $fd-primary;
      background: $fd-card;
      box-sizing: border-box;
    }
  }

  &--today.day--on .day__ball {
    background: $fd-primary;
  }
}

/* 内容卡 */
.card {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-md;

  &--flat {
    background: linear-gradient(180deg, #fff6ef 0%, #ffffff 60%);
  }

  &--money {
    background: linear-gradient(180deg, #fffaf3 0%, #ffffff 70%);
  }

  &__tag {
    display: block;
    font-size: 22rpx;
    color: $fd-primary;
    letter-spacing: 2rpx;
    margin-bottom: $fd-gap-md;
  }
}

.line {
  display: block;
  font-size: 28rpx;
  line-height: 1.95;
  color: $fd-text;

  &--first {
    font-size: 32rpx;
    font-weight: 600;
  }
}

.money {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;

  &__left,
  &__right {
    display: flex;
    flex-direction: column;
  }

  &__right {
    align-items: flex-end;
  }

  &__big {
    font-size: 52rpx;
    font-weight: 700;
    color: $fd-primary;
  }

  &__num {
    font-size: 34rpx;
    font-weight: 600;
    color: $fd-text;
  }

  &__sub {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }
}

.top {
  display: flex;
  align-items: baseline;
  margin-bottom: $fd-gap-md;

  &__name {
    font-size: 34rpx;
    font-weight: 600;
  }

  &__times {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-left: $fd-gap-sm;
  }
}

.progress {
  display: flex;
  flex-direction: column;
  padding-top: $fd-gap-md;
  border-top: 2rpx dashed $fd-line;

  &__big {
    font-size: 44rpx;
    font-weight: 700;
    color: $fd-primary;
    line-height: 1.3;
  }

  &__sub {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }
}

.empty-cta {
  padding: $fd-gap-lg 0;

  &__hint {
    display: block;
    text-align: center;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-md;
  }
}

.foot {
  display: block;
  text-align: center;
  font-size: 20rpx;
  color: $fd-text-weak;
  padding: $fd-gap-md 0 $fd-gap-xl;
}

.hint {
  display: block;
  text-align: center;
  font-size: 24rpx;
  color: $fd-text-weak;
  padding: 160rpx 0;

  &--fail {
    color: $fd-primary;
  }
}
</style>
