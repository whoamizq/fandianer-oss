<template>
  <view class="fd-page detail">
    <view v-if="loading" class="hint">正在翻这一条…</view>

    <fd-empty v-else-if="!sess" icon="🍽" text="这条记录不在了，可能被删了" btn-text="回到记录" @action="back" />

    <template v-else>
      <!-- 头图区 -->
      <view class="hero">
        <image v-if="sess.coverUrl" class="hero__cover" :src="mediaUrl(sess.coverUrl)" mode="aspectFill" />
        <text v-else class="hero__emoji">{{ emojiOf(sess.dishName) }}</text>

        <text class="hero__dish">{{ sess.dishName }}</text>
        <text class="hero__total">{{ durationText(sess.totalSeconds) }}</text>
        <text class="hero__when">{{ whenText }}</text>

        <view v-if="tags.length" class="tags">
          <text v-for="t in tags" :key="t" class="tag">{{ t }}</text>
        </view>
      </view>

      <!-- 这一顿的菜：计时是顿级的，菜只列出来并带各自的评分 -->
      <view v-if="dishes.length" class="fd-card panel">
        <text class="panel__title">这一顿的 {{ dishes.length }} 道菜</text>
        <view v-for="d in dishes" :key="d.dishId + '-' + d.name" class="dish">
          <image v-if="d.coverUrl" class="dish__cover" :src="mediaUrl(d.coverUrl)" mode="aspectFill" />
          <view v-else class="dish__cover dish__cover--ph">{{ emojiOf(d.name) }}</view>
          <view class="dish__mid">
            <text class="dish__name">{{ d.name }}</text>
            <text v-if="d.doneTime" class="dish__done">{{ clockOf(d.doneTime) }} 起锅</text>
          </view>
          <view class="dish__stars">
            <text v-for="n in 5" :key="n" class="rate__star" :class="{ 'rate__star--on': n <= (d.rating || 0) }">★</text>
          </view>
        </view>
      </view>

      <!-- 阶段拆解 -->
      <view class="fd-card panel">
        <text class="panel__title">时间花在哪一步</text>

        <view class="stack">
          <view
            v-for="st in stages"
            :key="st.type"
            class="stack__seg"
            :class="'stack__seg--' + st.type"
            :style="{ width: st.percent + '%' }"
          />
          <view v-if="!hasPercent" class="stack__seg stack__seg--empty" style="width: 100%" />
        </view>

        <view v-for="st in stages" :key="st.type" class="stage">
          <view class="stage__head">
            <text class="stage__name">
              <text class="stage__dot" :class="'stage__dot--' + st.type" />{{ st.typeText }}
            </text>
            <text class="stage__val">{{ durationText(st.seconds) }} · {{ st.percent }}%</text>
          </view>
          <view class="stage__track">
            <view
              class="stage__fill"
              :class="'stage__fill--' + st.type"
              :style="{ width: st.percent + '%' }"
            />
          </view>
        </view>

        <text v-if="insight" class="panel__note">{{ insight }}</text>
      </view>

      <!-- 评分：老记录没有菜清单时才用这个兜底，新记录直接看上面的每道菜 -->
      <view v-if="!dishes.length" class="fd-card panel">
        <text class="panel__title">用餐评价</text>
        <view class="rate">
          <text v-for="n in 5" :key="n" class="rate__star" :class="{ 'rate__star--on': n <= (sess.rating || 0) }">★</text>
          <text class="rate__text">{{ sess.rating ? `打了 ${sess.rating} 星` : '这次没评分' }}</text>
        </view>
      </view>

      <!-- 这顿花了多少：打完卡没记的，这里能补一笔 -->
      <view v-if="sess.orderId" class="fd-card panel">
        <view class="money">
          <view class="money__left">
            <text class="panel__title">这顿花了</text>
            <text class="money__val">{{ cost > 0 ? '¥' + cost : '还没记' }}</text>
          </view>
          <text class="money__btn" @tap="editCost">{{ cost > 0 ? '改一下' : '记一笔' }}</text>
        </view>
        <text class="money__note">记下来才能算出「这周吃了多少钱」，预算档位也靠它</text>
      </view>

      <!-- 底部数据交代：哪天几点收工的 -->
      <text class="foot">完成于 {{ fullTime }}<text v-if="sess.sessionId"> · 记录号 {{ sess.sessionId }}</text></text>
    </template>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getStatDaily, orderDetail, orderCost } from '@/api'
import { mediaUrl } from '@/utils/request'

const WEEK = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

const date = ref('')
const sessionId = ref(0)
const sess = ref(null)
const cost = ref(0)
const loading = ref(true)

// 0 秒的阶段不显示，避免出现「备菜 0 秒 · 0%」这种空行
const stages = computed(() => ((sess.value && sess.value.stages) || []).filter((s) => (s.seconds || 0) > 0))

// 这一顿的菜：顿级计时后一条会话对应多道菜，各自带评分
const dishes = computed(() => (sess.value && sess.value.dishes) || [])

const hasPercent = computed(() => stages.value.some((s) => s.percent > 0))

const whenText = computed(() => {
  if (!date.value) return ''
  const d = new Date(date.value + 'T00:00:00')
  const name = `${Number(date.value.slice(5, 7))}月${Number(date.value.slice(8, 10))}日`
  return `${name} ${WEEK[d.getDay()]} ${clockOf(sess.value && sess.value.endTime)} 收工`
})

const fullTime = computed(() => {
  const t = String((sess.value && sess.value.endTime) || '')
  return t ? t.replace('T', ' ').slice(0, 16) : '—'
})

const tags = computed(() => {
  if (!sess.value) return []
  const list = []
  if (sess.value.manual) list.push('手动补录')
  if (sess.value.pauseSeconds > 0) list.push(`中途暂停 ${durationText(sess.value.pauseSeconds)}`)
  return list
})

// 一句话结论：最拖的那一步 + 一句能立刻照做的建议
const insight = computed(() => {
  if (!sess.value) return ''
  if (sess.value.manual) {
    return '这条是补录的，三段按备菜 3 : 烹饪 5 : 收尾 2 估算，不是真实计时，所以只用来记个数。'
  }
  const list = stages.value.filter((s) => s.seconds > 0)
  if (!list.length) return '这次没留下阶段数据，只有总时长。'
  const top = list.reduce((a, b) => (a.seconds >= b.seconds ? a : b))
  const tip = {
    1: '切配挪到前一晚，第二天直接下锅，开火时间能压掉一半。',
    2: '先烧水再切菜，等水开的那几分钟不白站。',
    3: '装盒、洗碗留到最后一起来，别在中间来回切。'
  }
  return `最花时间的是${top.typeText}，占 ${top.percent}%。${tip[top.type] || ''}`
})

onLoad(async (q) => {
  date.value = q.date || ''
  sessionId.value = Number(q.sessionId || 0)
  await load()
})

async function load() {
  loading.value = true
  // 单条没有独立接口，从当天的聚合里挑出来，口径和后端保持一致
  try {
    const daily = await getStatDaily(date.value)
    const hit = (daily.sessions || []).find((s) => Number(s.sessionId) === sessionId.value)
    sess.value = hit || null
    // 金额挂在订单上，不挂在会话上；没订单的（比如手补的）就不显示金额块
    if (hit && hit.orderId) await loadCost(hit.orderId)
  } catch (e) {
    sess.value = null
  } finally {
    loading.value = false
  }
}

async function loadCost(orderId) {
  try {
    const o = await orderDetail(orderId)
    cost.value = Number(o.costAmount || 0)
  } catch (e) {
    cost.value = 0
  }
}

// 补记 / 改金额：一次只改这一单，填空就当作没花（0）
function editCost() {
  uni.showModal({
    title: '这顿花了多少',
    editable: true,
    placeholderText: '只填数字，比如 38.5',
    content: cost.value > 0 ? String(cost.value) : '',
    success: async (res) => {
      if (!res.confirm) return
      const money = Number(String(res.content || '').trim())
      if (!(money >= 0) || money > 5000) {
        uni.showToast({ title: '填个 0 到 5000 的数', icon: 'none' })
        return
      }
      try {
        await orderCost(sess.value.orderId, money)
        cost.value = money
        uni.showToast({ title: money > 0 ? `记下了 ¥${money}` : '改成没花钱了', icon: 'none' })
      } catch (e) {
        // request 层已提示
      }
    }
  })
}

function back() {
  uni.navigateBack({
    fail: () => uni.switchTab({ url: '/pages/record/index' })
  })
}

/* ------------------------------------------------------------ 展示 */

function durationText(sec) {
  const s = Math.max(0, Math.round(sec || 0))
  if (s < 60) return `${s} 秒`
  const m = Math.floor(s / 60)
  const r = s % 60
  return r ? `${m} 分 ${r} 秒` : `${m} 分钟`
}

function clockOf(t) {
  const str = String(t || '').replace('T', ' ')
  const idx = str.indexOf(' ')
  return idx > 0 ? str.slice(idx + 1, idx + 6) : ''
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
.hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: $fd-gap-lg 0 $fd-gap-xl;

  &__cover {
    width: 160rpx;
    height: 160rpx;
    border-radius: $fd-radius-card;
    margin-bottom: $fd-gap-md;
    box-shadow: $fd-shadow;
  }

  &__emoji {
    font-size: 96rpx;
    line-height: 1.2;
    margin-bottom: $fd-gap-xs;
  }

  &__dish {
    font-size: 34rpx;
    font-weight: 600;
  }

  &__total {
    font-size: 64rpx;
    font-weight: 700;
    color: $fd-primary;
    line-height: 1.4;
  }

  &__when {
    font-size: 24rpx;
    color: $fd-text-weak;
  }
}

.tags {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: $fd-gap-xs;
  margin-top: $fd-gap-md;
}

.tag {
  padding: 4rpx 16rpx;
  border-radius: 999rpx;
  background: rgba(255, 122, 69, 0.08);
  color: $fd-primary;
  font-size: 20rpx;
}

.panel {
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-md;

  &__title {
    display: block;
    font-size: 28rpx;
    font-weight: 600;
    margin-bottom: $fd-gap-md;
  }

  &__note {
    display: block;
    font-size: 22rpx;
    line-height: 1.8;
    color: $fd-text-sub;
    margin-top: $fd-gap-md;
    padding-top: $fd-gap-md;
    border-top: 2rpx dashed $fd-line;
  }
}

/* 三段堆叠总条 */
.stack {
  display: flex;
  height: 28rpx;
  border-radius: 999rpx;
  overflow: hidden;
  background: $fd-line;
  margin-bottom: $fd-gap-lg;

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

    &--empty {
      background: $fd-line;
    }
  }
}

/* 每段一行 */
.stage {
  margin-bottom: $fd-gap-md;

  &:last-of-type {
    margin-bottom: 0;
  }

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 8rpx;
  }

  &__name {
    font-size: 24rpx;
    color: $fd-text;
  }

  &__dot {
    display: inline-block;
    width: 14rpx;
    height: 14rpx;
    border-radius: 50%;
    margin-right: 10rpx;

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

  &__val {
    font-size: 22rpx;
    color: $fd-text-weak;
  }

  &__track {
    height: 10rpx;
    border-radius: 999rpx;
    background: $fd-line;
    overflow: hidden;
  }

  &__fill {
    height: 100%;
    border-radius: 999rpx;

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

.rate {
  display: flex;
  align-items: center;

  &__star {
    font-size: 40rpx;
    color: #e5e5e5;
    margin-right: 8rpx;

    &--on {
      color: $fd-primary;
    }
  }

  &__text {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-left: $fd-gap-xs;
  }
}

/* 这一顿的菜清单：左边缩略图，中间菜名和起锅时间，右边星星 */
.dish {
  display: flex;
  align-items: center;
  padding: $fd-gap-sm 0;

  &__cover {
    width: 72rpx;
    height: 72rpx;
    border-radius: $fd-radius-tag;
    background: $fd-bg;
    flex-shrink: 0;

    &--ph {
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 32rpx;
    }
  }

  &__mid {
    flex: 1;
    margin-left: $fd-gap-sm;
    display: flex;
    flex-direction: column;
  }

  &__name {
    font-size: 28rpx;
    color: $fd-text;
  }

  &__done {
    font-size: 20rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }

  &__stars {
    display: flex;
    flex-shrink: 0;

    .rate__star {
      font-size: 28rpx;
      margin-right: 4rpx;
    }
  }
}

.money {
  display: flex;
  align-items: center;
  justify-content: space-between;

  &__val {
    display: block;
    font-size: 40rpx;
    font-weight: 700;
    color: $fd-primary;
    margin-top: 6rpx;
  }

  &__btn {
    font-size: 24rpx;
    color: $fd-primary;
    padding: 10rpx 28rpx;
    border-radius: 999rpx;
    border: 2rpx solid #ffd2b8;
  }

  &__note {
    display: block;
    font-size: 21rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-sm;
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
}
</style>
