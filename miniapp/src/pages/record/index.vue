<template>
  <view class="fd-page record">
    <!-- 这一周：打卡日历，点哪天跳哪天，右边进周报 -->
    <view class="weekbar">
      <view class="weekbar__head">
        <text class="weekbar__title">{{ weekLabel }}</text>
        <text class="weekbar__more" @tap="goWeek">看周报 ›</text>
      </view>
      <view class="weekbar__dots">
        <view v-for="(d, i) in weekDays" :key="d.date" class="mini" @tap="jump(d.date)">
          <text class="mini__w">{{ WD[i] }}</text>
          <view
            class="mini__ball"
            :class="{ 'mini__ball--on': d.cooked, 'mini__ball--today': d.date === today, 'mini__ball--cur': d.date === date }"
          />
          <text class="mini__d" :class="{ 'mini__d--cur': d.date === date }">{{ Number(d.date.slice(8, 10)) }}</text>
        </view>
      </view>
    </view>

    <!-- 日期条：默认今天，可往前翻，也能点开日历选 -->
    <view class="datebar">
      <view class="datebar__arrow" @tap="step(-1)">‹</view>

      <picker mode="date" :value="date" :end="today" @change="onPick">
        <view class="datebar__mid">
          <text class="datebar__main">{{ dayTitle }}</text>
          <text class="datebar__sub">{{ daySub }}</text>
        </view>
      </picker>

      <view class="datebar__arrow" :class="{ 'is-off': isToday }" @tap="step(1)">›</view>
    </view>

    <text v-if="isMock" class="mock">当前显示示例数据</text>

    <view class="fillbar" @tap="goManual">
      <text class="fillbar__text">忘了点结束？</text>
      <text class="fillbar__more">补录一条 ›</text>
    </view>

    <!-- 当天概览 -->
    <view v-if="daily && daily.hasCook" class="summary fd-card">
      <view class="summary__top">
        <view class="summary__left">
          <text class="summary__big">{{ bigDuration(daily.totalSeconds) }}</text>
          <text class="summary__cap">总共花了</text>
        </view>
        <view class="summary__right">
          <text class="summary__muted">{{ daily.mealCount }} 顿 · {{ daily.dishCount }} 道菜</text>
          <text class="summary__muted">平均一顿 {{ durationText(daily.avgSeconds) }}</text>
        </view>
      </view>

      <view class="chips">
        <text class="chip">连续 {{ daily.streakDays }} 天</text>
        <text class="chip">蔬菜 {{ daily.veggieText }}</text>
        <text class="chip">油炸 {{ daily.friedCount }} 次</text>
        <text v-if="daily.spendAmount > 0" class="chip">买菜 ¥{{ daily.spendAmount }}</text>
      </view>

      <text v-if="slowest" class="summary__hint">最花时间：{{ slowest.typeText }} {{ durationText(slowest.seconds) }}</text>
    </view>

    <!-- 明细 -->
    <view v-if="daily && daily.hasCook" class="listhead">
      <text class="listhead__title">这一天做的饭</text>
      <text class="listhead__sub">一顿一条，点开看时间花在哪一步</text>
    </view>

    <view v-for="s in sessions" :key="s.sessionId" class="sess" @tap="openDetail(s)">
      <view class="sess__top">
        <image v-if="s.coverUrl" class="sess__cover" :src="mediaUrl(s.coverUrl)" mode="aspectFill" />
        <view v-else class="sess__cover sess__cover--ph">{{ emojiOf(s.dishName) }}</view>

        <view class="sess__info">
          <view class="sess__row">
            <text class="sess__name">{{ s.dishName }}</text>
            <text v-if="s.manual" class="sess__flag">补录</text>
          </view>
          <text class="sess__meta">{{ s.mealTypeText }} · {{ clockOf(s.endTime) }} 收工<text v-if="s.pauseSeconds"> · 中途停 {{ durationText(s.pauseSeconds) }}</text></text>
        </view>

        <view class="sess__right">
          <text class="sess__time">{{ durationText(s.totalSeconds) }}</text>
          <text class="sess__stars">{{ stars(s.rating) }}</text>
        </view>
      </view>

      <view v-if="segsOf(s).length" class="bar">
        <view
          v-for="st in segsOf(s)"
          :key="st.type"
          class="bar__seg"
          :class="'bar__seg--' + st.type"
          :style="{ width: st.percent + '%' }"
        />
      </view>
      <view v-else class="bar bar--empty" />

      <view class="legend">
        <text v-for="st in segsOf(s)" :key="st.type" class="legend__item">
          <text class="legend__dot" :class="'legend__dot--' + st.type" />{{ st.typeText }} {{ durationText(st.seconds) }}
        </text>
      </view>
    </view>

    <view v-if="loading" class="hint">正在翻记录…</view>

    <view v-else-if="failed" class="hint hint--fail" @tap="load">
      没读到记录，点这里重试
    </view>

    <fd-empty
      v-else-if="daily && !daily.hasCook"
      icon="🍳"
      :text="emptyText"
      btn-text="去点一餐"
      @action="goHome"
    />
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { getStatDaily, getStatWeekly, USE_MOCK } from '@/api'
import { mediaUrl } from '@/utils/request'

const WEEK = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
// 周条按周一到周日排，和后端 days 的顺序一致
const WD = ['一', '二', '三', '四', '五', '六', '日']

const pad = (n) => String(n).padStart(2, '0')
const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`

const today = ymd(new Date())
const date = ref(today)
const daily = ref(null)
const week = ref(null)
const loading = ref(false)
const failed = ref(false)
const isMock = USE_MOCK

const sessions = computed(() => (daily.value && daily.value.sessions) || [])
const isToday = computed(() => date.value === today)

const monday = computed(() => mondayOf(date.value))

// 接口给了几天就用几天，没给就自己补七个空点，日历不会因为请求失败而变形
const weekDays = computed(() => {
  const list = (week.value && week.value.days) || []
  if (list.length === 7) return list
  return [0, 1, 2, 3, 4, 5, 6].map((n) => ({
    date: shift(monday.value, n),
    dishCount: 0,
    cooked: false
  }))
})

const weekLabel = computed(() => {
  const ws = monday.value
  const name = ws === mondayOf(today) ? '本周' : `${Number(ws.slice(5, 7))}月${Number(ws.slice(8, 10))}日那周`
  const n = week.value ? week.value.cookCount : 0
  return n ? `${name} ${n} 顿` : `${name} 还没开火`
})

const dayTitle = computed(() => {
  if (isToday.value) return '今天'
  if (date.value === shift(today, -1)) return '昨天'
  return `${Number(date.value.slice(5, 7))}月${Number(date.value.slice(8, 10))}日`
})

const daySub = computed(() => {
  const d = new Date(date.value + 'T00:00:00')
  const w = WEEK[d.getDay()]
  return isToday.value ? `${Number(date.value.slice(5, 7))}月${Number(date.value.slice(8, 10))}日 ${w}` : w
})

const emptyText = computed(() => (isToday.value ? '今天还没开火' : '这天没开火'))

// 各阶段累加，找出这一天最拖的一步
const slowest = computed(() => {
  const list = sessions.value
  if (!list.length) return null
  const sum = {}
  let text = {}
  list.forEach((s) => {
    ;(s.stages || []).forEach((st) => {
      sum[st.type] = (sum[st.type] || 0) + st.seconds
      text[st.type] = st.typeText
    })
  })
  const keys = Object.keys(sum)
  if (!keys.length) return null
  const top = keys.reduce((a, b) => (sum[a] >= sum[b] ? a : b))
  return sum[top] > 0 ? { typeText: text[top], seconds: sum[top] } : null
})

onShow(() => {
  // 从周报页点某一天回来时，直接落到那天
  const pending = uni.getStorageSync('fd_pending_record_date')
  if (pending) {
    uni.removeStorageSync('fd_pending_record_date')
    date.value = pending > today ? today : pending
    daily.value = null
  }
  load()
})

onPullDownRefresh(async () => {
  await load()
  uni.stopPullDownRefresh()
})

async function load() {
  loading.value = true
  failed.value = false
  // 周条和当天明细各自独立，一个挂了不影响另一个
  getStatWeekly(monday.value)
    .then((w) => {
      week.value = w
    })
    .catch(() => {
      week.value = null
    })

  try {
    daily.value = await getStatDaily(date.value)
  } catch (e) {
    // 未来日期后端会报错，这里退回去再读一次
    if (date.value > today) {
      date.value = today
      return load()
    }
    daily.value = null
    failed.value = true
  } finally {
    loading.value = false
  }
}

function mondayOf(base) {
  return shift(base, -((new Date(base + 'T00:00:00').getDay() + 6) % 7))
}

function shift(base, n) {
  const d = new Date(base + 'T00:00:00')
  d.setDate(d.getDate() + n)
  return ymd(d)
}

function jump(d) {
  if (d > today) return
  date.value = d
  daily.value = null
  load()
}

function goWeek() {
  uni.navigateTo({ url: `/pages/record/week?weekStart=${monday.value}` })
}

function step(n) {
  const next = shift(date.value, n)
  if (next > today) return
  date.value = next
  daily.value = null // 先清掉，避免旧数据顶着新日期闪一下
  load()
}

function onPick(e) {
  date.value = e.detail.value
  daily.value = null
  load()
}

function openDetail(s) {
  uni.navigateTo({
    url: `/pages/record/detail?date=${date.value}&sessionId=${s.sessionId}`
  })
}

function goHome() {
  uni.switchTab({ url: '/pages/home/index' })
}

function goManual() {
  uni.navigateTo({ url: '/pages/cook/manual' })
}

/* ------------------------------------------------------------ 展示 */

// 0 秒的阶段不画：真实做饭时三段都有值，只有测试或补录才会出现 0，
// 留着会在图例里堆「备菜 0 秒」这种噪音
function segsOf(s) {
  const stages = (s.stages || []).filter((st) => (st.seconds || 0) > 0)
  const sum = stages.reduce((a, b) => a + (b.percent || 0), 0)
  return sum > 0 ? stages : []
}

function durationText(sec) {
  const s = Math.max(0, Math.round(sec || 0))
  if (s < 60) return `${s} 秒`
  const m = Math.floor(s / 60)
  const r = s % 60
  return r ? `${m} 分 ${r} 秒` : `${m} 分钟`
}

function bigDuration(sec) {
  const s = Math.max(0, Math.round(sec || 0))
  if (s < 60) return `${s} 秒`
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  if (!h) return `${m} 分钟`
  return m ? `${h} 小时 ${m} 分` : `${h} 小时`
}

function clockOf(t) {
  // 后端 LocalDateTime 序列化成 2026-12-10T18:42:10，统一成空格再截时分
  const str = String(t || '').replace('T', ' ')
  const idx = str.indexOf(' ')
  return idx > 0 ? str.slice(idx + 1, idx + 6) : ''
}

function stars(n) {
  const c = Number(n) || 0
  return c ? '★'.repeat(c) : '还没评分'
}

function emojiOf(name) {
  const map = {
    番茄炒蛋: '🍅',
    蒜蓉西兰花: '🥦',
    土豆炖牛肉: '🍲',
    青椒肉丝: '🌶',
    糖醋排骨: '🍖',
    蛋炒饭: '🍚'
  }
  return map[name] || '🍽'
}
</script>

<style lang="scss" scoped>
/* 补录入口：做得轻一点，是兜底功能，不该抢日历的注意力 */
.fillbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14rpx $fd-gap-md;
  margin-bottom: $fd-gap-md;

  &__text {
    font-size: 22rpx;
    color: $fd-text-weak;
  }

  &__more {
    font-size: 22rpx;
    color: $fd-primary;
  }
}

/* 这一周的打卡条 */
.weekbar {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-md $fd-gap-lg;
  margin-bottom: $fd-gap-md;

  &__head {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    margin-bottom: $fd-gap-sm;
  }

  &__title {
    font-size: 24rpx;
    color: $fd-text-sub;
  }

  &__more {
    font-size: 22rpx;
    color: $fd-primary;
  }

  &__dots {
    display: flex;
    justify-content: space-between;
  }
}

.mini {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;

  &__w {
    font-size: 18rpx;
    color: $fd-text-weak;
  }

  &__ball {
    width: 14rpx;
    height: 14rpx;
    border-radius: 50%;
    background: #ededed;
    margin: 8rpx 0;

    &--on {
      background: $fd-primary;
    }

    &--today {
      width: 18rpx;
      height: 18rpx;
      margin: 6rpx 0;
      border: 3rpx solid $fd-primary;
      background: $fd-card;
      box-sizing: border-box;
    }

    &--today.mini__ball--on {
      background: $fd-primary;
    }
  }

  &__d {
    font-size: 18rpx;
    color: $fd-text-weak;

    &--cur {
      color: $fd-primary;
      font-weight: 600;
    }
  }
}

/* 日期条 */
.datebar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: $fd-gap-md;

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
    color: $fd-text;
  }

  &__sub {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 2rpx;
  }
}

.mock {
  display: block;
  text-align: center;
  font-size: 20rpx;
  color: $fd-text-weak;
  padding: 6rpx 0 $fd-gap-sm;
}

/* 当天概览 */
.summary {
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-lg;

  &__top {
    display: flex;
    align-items: flex-end;
    justify-content: space-between;
  }

  &__left {
    display: flex;
    flex-direction: column;
  }

  &__big {
    font-size: 56rpx;
    font-weight: 700;
    color: $fd-primary;
    line-height: 1.2;
  }

  &__cap {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }

  &__right {
    display: flex;
    flex-direction: column;
    align-items: flex-end;
  }

  &__muted {
    font-size: 24rpx;
    color: $fd-text-sub;
    line-height: 1.7;
  }

  &__hint {
    display: block;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-md;
    padding-top: $fd-gap-md;
    border-top: 2rpx dashed $fd-line;
  }
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: $fd-gap-xs;
  margin-top: $fd-gap-md;
}

.chip {
  padding: 6rpx 18rpx;
  border-radius: 999rpx;
  background: rgba(255, 122, 69, 0.08);
  color: $fd-primary;
  font-size: 22rpx;
}

/* 小标题 */
.listhead {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: $fd-gap-md;

  &__title {
    font-size: 30rpx;
    font-weight: 600;
  }

  &__sub {
    font-size: 20rpx;
    color: $fd-text-weak;
  }
}

/* 单条记录 */
.sess {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-md $fd-gap-lg;
  margin-bottom: $fd-gap-md;

  &:active {
    background: #fffaf5;
  }

  &__top {
    display: flex;
    align-items: center;
  }

  &__cover {
    width: 88rpx;
    height: 88rpx;
    border-radius: $fd-radius-btn;
    background: #f6f6f6;
    flex-shrink: 0;

    &--ph {
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 44rpx;
    }
  }

  &__info {
    flex: 1;
    min-width: 0;
    padding: 0 $fd-gap-sm;
  }

  &__row {
    display: flex;
    align-items: center;
  }

  &__name {
    font-size: 30rpx;
    font-weight: 600;
    max-width: 320rpx;
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }

  &__flag {
    margin-left: $fd-gap-xs;
    padding: 0 10rpx;
    font-size: 18rpx;
    line-height: 30rpx;
    border-radius: $fd-radius-tag;
    color: $fd-warning;
    background: $fd-fair-bg;
  }

  &__meta {
    display: block;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 6rpx;
  }

  &__right {
    display: flex;
    flex-direction: column;
    align-items: flex-end;
    flex-shrink: 0;
  }

  &__time {
    font-size: 26rpx;
    color: $fd-text;
    font-weight: 600;
  }

  &__stars {
    font-size: 20rpx;
    color: $fd-primary;
    margin-top: 6rpx;
  }
}

/* 三段条形图 */
.bar {
  display: flex;
  height: 12rpx;
  border-radius: 999rpx;
  overflow: hidden;
  margin-top: $fd-gap-md;
  background: $fd-line;

  &--empty {
    background: $fd-line;
  }

  &__seg {
    height: 100%;

    &--1 {
      background: #ffc53d;
    }

    &--2 {
      background: $fd-primary;
    }

    &--3 {
      background: $fd-success;
    }
  }
}

.legend {
  display: flex;
  flex-wrap: wrap;
  gap: $fd-gap-md;
  margin-top: $fd-gap-xs;

  &__item {
    font-size: 20rpx;
    color: $fd-text-weak;
  }

  &__dot {
    display: inline-block;
    width: 12rpx;
    height: 12rpx;
    border-radius: 50%;
    margin-right: 8rpx;

    &--1 {
      background: #ffc53d;
    }

    &--2 {
      background: $fd-primary;
    }

    &--3 {
      background: $fd-success;
    }
  }
}

.hint {
  display: block;
  text-align: center;
  font-size: 24rpx;
  color: $fd-text-weak;
  padding: $fd-gap-xl 0;

  &--fail {
    color: $fd-primary;
  }
}
</style>
