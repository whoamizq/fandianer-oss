<template>
  <view class="home">
    <!-- 顶部：自定义导航，跟着状态栏高度走 -->
    <view class="home__header" :style="{ paddingTop: statusBarHeight + 'px' }">
      <view class="home__nav" :style="{ paddingRight: navRight + 'px' }">
        <text class="home__brand">饭点儿</text>
        <text class="home__date">{{ todayText }}</text>
      </view>
      <text class="home__title">{{ title }}</text>
      <text class="home__sub">{{ subtitle }}</text>
    </view>

    <!-- 菜卡 -->
    <view class="home__body">
      <view
        v-for="dish in dishes"
        :key="dish.id"
        class="dish"
        :class="{ 'dish--active': selectedId === dish.id }"
        @tap="selectedId = dish.id"
      >
        <view class="dish__cover">
          <text class="dish__emoji">{{ emojiOf(dish) }}</text>
        </view>
        <view class="dish__info">
          <view class="dish__line1">
            <text class="dish__name">{{ dish.name }}</text>
            <text class="dish__time">{{ dish.estimateMinutes }} 分钟</text>
          </view>
          <view class="dish__line2">
            <fd-tag :text="'带饭' + lunchText(dish.lunchScore)" :type="lunchType(dish.lunchScore)" />
            <fd-tag :text="spicyText(dish.spicyLevel)" />
            <fd-tag :text="meatText(dish.meatType)" />
          </view>
        </view>
      </view>

      <view v-if="!loading && !dishes.length" class="home__empty">
        <fd-empty :icon="exhausted ? '🎲' : '🥬'" :text="emptyText" btn-text="去添菜" @action="goDishList" />
      </view>
    </view>

    <!-- 底部操作区 -->
    <view class="home__actions">
      <view class="fd-btn fd-btn--ghost home__btn" @tap="refresh">{{ mode === 'random' ? '换一个' : '换一批' }}</view>
      <view class="fd-btn home__btn" @tap="choose">就它了</view>
    </view>

    <!-- 随机点菜入口：卡了几秒就交给运气 -->
    <view class="home__dice" @tap="toggleMode">
      <text class="home__dice-text">{{ mode === 'random' ? '← 还是自己挑吧' : '🎲 不知道吃啥，摇一道' }}</text>
    </view>

    <!-- 有想法的时候别逼人摇：直接进菜谱库勾 -->
    <view class="home__lib" @tap="goPickFromLib">
      <text class="home__lib-text">有想吃的？去菜谱库挑 ›</text>
    </view>

    <!-- 老规矩：比随机更讨喜的入口 -->
    <view v-if="habits.length" class="habits">
      <text class="habits__label">当前时段常点：</text>
      <text v-for="h in habits" :key="h.dishId" class="habits__item" @tap="pickHabit(h)">{{ h.name }}</text>
    </view>

    <!-- 待做订单：做饭人视角的入口 -->
    <view v-if="pendingOrder" class="pending">
      <view class="pending__top" @tap="goCook">
        <view class="pending__left">
          <text class="pending__title">{{ needAccept ? '有人点了：' : '' }}{{ pendingTitle }}</text>
          <text class="pending__sub">{{ pendingSub }}</text>
        </view>
        <text class="pending__go">{{ goText }}</text>
      </view>
      <view class="pending__ops">
        <text class="pending__op pending__op--money" @tap="editCost">
          {{ costOf(pendingOrder) > 0 ? '这顿花了 ¥' + costOf(pendingOrder) : '记一下花了多少' }}
        </text>
        <text class="pending__op" @tap="addDish">加一道</text>
        <text v-if="pendingOrder.status !== 2" class="pending__op" @tap="replaceDish">换一道</text>
        <text class="pending__op" @tap="changeServings">{{ pendingOrder.servings > 2 ? '改份数（' + pendingOrder.servings + '份）' : '来人吃饭' }}</text>
        <text v-if="pendingOrder.status !== 2" class="pending__op pending__op--warn" @tap="cancelOrder">不做了</text>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import {
  getRecommend,
  randomPick,
  randomReject,
  getHabits,
  orderPending,
  orderAccept,
  orderCancel,
  orderServings,
  orderCost
} from '@/api'

const statusBarHeight = ref(20)
// 胶囊让位宽度（px），只在微信小程序里有值
const navRight = ref(0)
const loading = ref(false)
const dishes = ref([])
const selectedId = ref(0)
const habits = ref([])
const pendingOrder = ref(null)
const enteringKitchen = ref(false)
const mode = ref('recommend') // recommend 三选一 / random 随机一道
const mealType = ref(1)
const pickId = ref(0) // 随机模式下命中的那张牌，接受时要带上
const exhausted = ref(false) // 今天换牌次数到顶了
const shownIds = ref([])

const todayText = computed(() => {
  const d = new Date()
  const week = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()]
  return `${d.getMonth() + 1}月${d.getDate()}日 ${week}`
})

// OrderVO 里菜在 dishes[]，第一道当标题，多道显示「等 N 道」
const pendingTitle = computed(() => {
  const o = pendingOrder.value
  if (!o || !o.dishes || !o.dishes.length) return ''
  const first = o.dishes[0].name
  const names = o.dishes.length > 1 ? `${first} 等 ${o.dishes.length} 道` : first
  return o.status === 2 ? `正在做：${names}` : names
})

// 待接单 / 已接单 / 正在做 是三种不同的动作，卡片文案得跟着变
const pendingSub = computed(() => {
  const o = pendingOrder.value
  if (!o) return ''
  // 同一天同一餐的第二顿，得说清楚是哪一顿，不然会以为卡片重复了
  const roundTag = o.round > 1 ? `第${cnNum(o.round)}顿 · ` : ''
  const dayTag = o.orderDate && o.orderDate !== todayStr()
    ? `${Number(o.orderDate.slice(5, 7))}/${Number(o.orderDate.slice(8, 10))} 的单 · `
    : ''
  const tag = dayTag + roundTag
  if (o.status === 2) return `${tag}点击「继续」查看制作进度`
  if (o.status === 0) return `${tag}还没接单，接了就能开始做饭`
  if (o.status === 5) return `${tag}有菜被换过，需要重新接单`
  return `${tag}已接单，点「开始做饭」才开始计时`
})

// 0 待接单 / 5 部分换菜：这两种都要先接单；1 已接单、2 正在做都直接回厨房
const needAccept = computed(() => {
  const s = pendingOrder.value?.status
  return s === 0 || s === 5
})

const goText = computed(() => {
  const s = pendingOrder.value?.status
  if (s === 0) return '接单 →'
  if (s === 5) return '重新接单 →'
  if (s === 2) return '继续 ›'
  return '开始做饭 ›'
})

function todayStr() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function cnNum(n) {
  return { 1: '一', 2: '二', 3: '三', 4: '四', 5: '五' }[n] || n
}

const title = computed(() => (mode.value === 'random' ? '随机选菜' : '下一餐吃什么？'))
const subtitle = computed(() =>
  mode.value === 'random' ? '结合口味偏好与近期点单记录推荐' : '选好菜品，确认份数后生成采购清单'
)
const emptyText = computed(() =>
  exhausted.value ? '今天换到头了，自己挑一道，或者明天再摇' : '菜谱库把你卡住了，先添几道你会做的？'
)

onShow(() => {
  statusBarHeight.value = uni.getStorageSync('statusBarHeight') || 20
  measureCapsule()
  loadAll()
})

/**
 * 自定义导航栏下面，右上角那三个点（胶囊）是盖在页面上的，
 * 日期贴着右边就会被压住。量一下胶囊左边界，把右边让出来。
 */
function measureCapsule() {
  // #ifdef MP-WEIXIN
  try {
    const rect = uni.getMenuButtonBoundingClientRect()
    const win = uni.getSystemInfoSync().windowWidth
    // 再留 8px，免得贴着胶囊边缘显得挤
    if (rect && rect.left) navRight.value = win - rect.left + 8
  } catch (e) {
    navRight.value = 0
  }
  // #endif
}

async function loadAll() {
  loading.value = true
  // 重新进页面等于重新开局：换一批的「已看过」清单要清掉
  shownIds.value = []
  try {
    const [list, hs] = await Promise.all([getRecommend(), getHabits(mealType.value)])
    dishes.value = list || []
    selectedId.value = dishes.value[0]?.id || 0
    shownIds.value = (list || []).map((d) => d.id)
    habits.value = hs || []
  } catch (e) {
    dishes.value = []
  } finally {
    loading.value = false
  }
  loadPending()
}

// 待做订单单独拉，失败不影响上面的菜卡
async function loadPending() {
  try {
    const list = await orderPending()
    pendingOrder.value = list?.[0] || null
  } catch (e) {
    pendingOrder.value = null
  }
}

/** RandomPickVO 是扁平的，没有 dish 子对象，这里摊成菜卡的形状 */
function asDish(vo) {
  return {
    id: vo.dishId,
    name: vo.name,
    coverUrl: vo.coverUrl,
    lunchScore: vo.lunchScore,
    spicyLevel: vo.spicyLevel,
    estimateMinutes: vo.estimateMinutes,
    tasteTags: vo.tasteTags,
    reason: vo.reason
  }
}

async function loadRandom() {
  loading.value = true
  try {
    const res = await randomPick({ mealType: mealType.value })
    pickId.value = res?.pickId || 0
    dishes.value = res && res.dishId ? [asDish(res)] : []
    selectedId.value = dishes.value[0]?.id || 0
    exhausted.value = !!(res && res.exhausted)
    return res
  } catch (e) {
    uni.showToast({ title: '没抽到，再试一次', icon: 'none' })
    return null
  } finally {
    loading.value = false
  }
}

async function refresh() {
  if (loading.value) return
  if (mode.value === 'random') {
    // 换牌要真的记一次否决：不然后端 maxReject 形同虚设，采纳率也没法复盘
    loading.value = true
    try {
      if (pickId.value) {
        await randomReject(pickId.value)
        pickId.value = 0
      }
    } catch (e) {
      loading.value = false
      return
    }
    loading.value = false
    // 到上限时后端会返回 exhausted 且没有菜，这时不再拿那张已作废的牌
    const res = await loadRandom()
    if (res && res.exhausted) uni.showToast({ title: '今天换到头了，自己挑吧', icon: 'none' })
    return
  }
  loading.value = true
  try {
    // 把已经看过的 id 带上，让后端排掉，才能真的换下一批
    const list = shownIds.value.length >= 200 ? [] : await getRecommend({ exclude: shownIds.value.join(',') })
    if (!list || !list.length) {
      // 换到底了：清空重来，别让人按了没反应
      shownIds.value = []
      uni.showToast({ title: '今天换到头了，从头再来', icon: 'none' })
      const again = await getRecommend()
      dishes.value = again || []
      selectedId.value = dishes.value[0]?.id || 0
      shownIds.value = (again || []).map((d) => d.id)
      return
    }
    dishes.value = list
    selectedId.value = list[0]?.id || 0
    shownIds.value = shownIds.value.concat(list.map((d) => d.id))
  } catch (e) {
    uni.showToast({ title: '没刷出来，再试一次', icon: 'none' })
  } finally {
    loading.value = false
  }
}

function toggleMode() {
  mode.value = mode.value === 'random' ? 'recommend' : 'random'
  pickId.value = 0
  exhausted.value = false
  if (mode.value === 'random') loadRandom()
  else loadAll()
}

function choose() {
  const dish = dishes.value.find((d) => d.id === selectedId.value) || dishes.value[0]
  if (!dish) return
  // #ifdef MP-WEIXIN
  uni.vibrateShort({ type: 'light' })
  // #endif
  const pick = pickId.value ? `&pickId=${pickId.value}` : ''
  uni.navigateTo({
    url: `/pages/order/confirm?dishId=${dish.id}&dishName=${encodeURIComponent(dish.name)}&minutes=${dish.estimateMinutes || ''}${pick}`
  })
}

function pickHabit(h) {
  uni.navigateTo({ url: `/pages/order/confirm?dishId=${h.dishId}&dishName=${encodeURIComponent(h.name)}` })
}

function goDishList() {
  uni.navigateTo({ url: '/pages/dish/list' })
}

// 直接进菜谱库的多选模式，勾几道一起去点单
function goPickFromLib() {
  uni.navigateTo({ url: '/pages/dish/list?pick=order' })
}

async function goCook() {
  const o = pendingOrder.value
  if (!o || enteringKitchen.value) return
  enteringKitchen.value = true
  try {
    if (needAccept.value) {
      await orderAccept(o.id)
      await loadPending()
      uni.showToast({ title: '已接单，点击开始做饭后计时', icon: 'none' })
      return
    }
    await uni.navigateTo({ url: '/pages/cook/index?orderId=' + o.id })
  } catch {
    await loadPending()
  } finally {
    enteringKitchen.value = false
  }
}

/** 加一道：进菜谱列表的选择模式，选完直接落到这单里 */
function addDish() {
  const o = pendingOrder.value
  if (!o) return
  uni.navigateTo({ url: `/pages/dish/list?pick=add&orderId=${o.id}` })
}

/** 换一道：一单最多 3 道，多道菜时先选择要替换的明细 */
function replaceDish() {
  const o = pendingOrder.value
  if (!o || !o.dishes || !o.dishes.length) return
  if (o.dishes.length === 1) {
    openReplace(o.dishes[0])
    return
  }
  uni.showActionSheet({
    itemList: o.dishes.map((d) => d.name),
    success(res) {
      openReplace(o.dishes[res.tapIndex])
    }
  })
}

function openReplace(dish) {
  uni.navigateTo({
    url: `/pages/dish/list?pick=replace&orderDishId=${dish.orderDishId}&from=${encodeURIComponent(dish.name)}`
  })
}

/** 金额显示：接口给 0 表示还没记，0.00 太丑，统一成「没记」 */
function costOf(o) {
  const v = Number((o && o.costAmount) || 0)
  return v > 0 ? v : 0
}

/**
 * 记这一顿花多少。买菜回来就能记，不必等做完——
 * 后端 setCost 只拦「已撤销」，什么时候记都行。
 */
function editCost() {
  const o = pendingOrder.value
  if (!o) return
  const now = costOf(o)
  uni.showModal({
    title: '这顿花了多少',
    editable: true,
    placeholderText: '只填数字，比如 38.5',
    content: now > 0 ? String(now) : '',
    success: async (res) => {
      if (!res.confirm) return
      const money = Number(String(res.content || '').trim())
      if (!(money >= 0) || money > 5000) {
        uni.showToast({ title: '填个 0 到 5000 的数', icon: 'none' })
        return
      }
      try {
        await orderCost(o.id, money)
        o.costAmount = money
        uni.showToast({ title: money > 0 ? `记下了 ¥${money}` : '改成没花钱了', icon: 'none' })
      } catch (e) {
        // request 层已提示
      }
    }
  })
}

/** 来人吃饭：只改这一单的份数，采购量跟着变，家庭默认份数不动 */
function changeServings() {
  const o = pendingOrder.value
  if (!o) return
  const options = [2, 3, 4, 6, 8, 10]
  uni.showActionSheet({
    itemList: options.map((n) => `${n} 份（约 ${n} 人）`),
    success: async (res) => {
      const n = options[res.tapIndex]
      try {
        await orderServings(o.id, n)
        uni.showToast({ title: `按 ${n} 份买菜`, icon: 'none' })
        loadPending()
      } catch (e) {
        // request 层已提示
      }
    }
  })
}

function cancelOrder() {
  const o = pendingOrder.value
  if (!o) return
  uni.showModal({
    title: '这一餐不做了？',
    content: '撤掉后清单里对应的食材会一起消失，已经勾好的保留',
    confirmText: '撤掉',
    cancelText: '留着',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await orderCancel(o.id)
        uni.showToast({ title: '撤掉了', icon: 'none' })
        loadPending()
      } catch (e) {
        // request 层已提示
      }
    }
  })
}

/* ---- 展示文案 ---- */
function lunchText(s) {
  return { 1: '差', 2: '良', 3: '优' }[s] || '良'
}
function lunchType(s) {
  return { 1: 'poor', 2: 'fair', 3: 'good' }[s] || 'fair'
}
function spicyText(s) {
  return ['不辣', '微辣', '中辣', '重辣'][s] || '不辣'
}
function meatText(m) {
  return { 1: '纯素', 2: '半荤', 3: '纯荤' }[m] || '半荤'
}
function emojiOf(d) {
  if (d.meatType === 1) return '🥦'
  if (d.meatType === 3) return '🍖'
  return '🍳'
}
</script>

<style lang="scss" scoped>
.home {
  min-height: 100vh;
  display: flex;
  flex-direction: column;

  &__header {
    padding: 0 $fd-gap-lg $fd-gap-md;
  }

  &__nav {
    height: 88rpx;
    display: flex;
    align-items: center;
    justify-content: space-between;
  }

  &__brand {
    font-size: 34rpx;
    font-weight: 600;
    letter-spacing: 2rpx;
  }

  &__date {
    font-size: 24rpx;
    color: $fd-text-weak;
  }

  &__title {
    display: block;
    font-size: 40rpx;
    font-weight: 600;
    margin-top: $fd-gap-md;
  }

  &__sub {
    display: block;
    font-size: 24rpx;
    color: $fd-text-sub;
    margin-top: $fd-gap-xs;
  }

  &__body {
    flex: 1;
    padding: 0 $fd-gap-lg;
  }

  &__empty {
    margin-top: 80rpx;
  }

  &__actions {
    display: flex;
    gap: $fd-gap-md;
    padding: $fd-gap-md $fd-gap-lg 0;
  }

  &__btn {
    flex: 1;
  }
}

.dish {
  display: flex;
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-md;
  margin-bottom: $fd-gap-md;
  border: 2rpx solid transparent;
  transition: border-color 0.15s;

  &--active {
    border-color: $fd-primary;
  }

  &__cover {
    width: 160rpx;
    height: 120rpx;
    border-radius: 16rpx;
    background: #fff3e8;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-right: $fd-gap-md;
    flex-shrink: 0;
  }

  &__emoji {
    font-size: 56rpx;
  }

  &__info {
    flex: 1;
    display: flex;
    flex-direction: column;
    justify-content: center;
    min-width: 0;
  }

  &__line1 {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
  }

  &__name {
    font-size: 32rpx;
    font-weight: 600;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__time {
    font-size: 24rpx;
    color: $fd-text-weak;
    flex-shrink: 0;
    margin-left: $fd-gap-sm;
  }

  &__line2 {
    margin-top: $fd-gap-sm;
  }
}

.home__dice {
  display: flex;
  justify-content: center;
  padding: 0 $fd-gap-lg $fd-gap-sm;

  &-text {
    font-size: 24rpx;
    color: $fd-text-weak;
    padding: 10rpx 24rpx;
    border-radius: 999rpx;
    background: rgba(255, 122, 69, 0.08);
  }
}

.home__lib {
  display: flex;
  justify-content: center;
  padding: $fd-gap-sm $fd-gap-lg $fd-gap-md;

  &-text {
    font-size: 24rpx;
    color: $fd-text-sub;
  }
}

.habits {
  padding: $fd-gap-md $fd-gap-lg;
  display: flex;
  flex-wrap: wrap;
  align-items: center;

  &__label {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-right: $fd-gap-xs;
  }

  &__item {
    font-size: 24rpx;
    color: $fd-primary;
    margin-right: $fd-gap-md;
  }
}

.pending {
  margin: 0 $fd-gap-lg $fd-gap-lg;
  padding: $fd-gap-md $fd-gap-lg;
  background: #fff3e8;
  border-radius: $fd-radius-card;

  &__top {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }

  &__title {
    display: block;
    font-size: 28rpx;
    font-weight: 600;
  }

  &__sub {
    display: block;
    font-size: 22rpx;
    color: $fd-text-sub;
    margin-top: 4rpx;
  }

  &__go {
    font-size: 26rpx;
    color: $fd-primary;
    flex-shrink: 0;
  }

  &__ops {
    display: flex;
    flex-wrap: wrap;
    gap: $fd-gap-md;
    margin-top: $fd-gap-md;
    padding-top: $fd-gap-sm;
    border-top: 2rpx solid rgba(255, 122, 69, 0.15);
  }

  &__op {
    font-size: 24rpx;
    color: $fd-primary;

    &--warn {
      color: $fd-text-weak;
    }

    /* 金额是这一行里最该被点到的，单独给底色 */
    &--money {
      background: rgba(255, 122, 69, 0.1);
      border-radius: 999rpx;
      padding: 6rpx 18rpx;
      font-weight: 600;
    }
  }
}
</style>
