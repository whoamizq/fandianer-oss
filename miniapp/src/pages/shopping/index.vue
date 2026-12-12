<template>
  <view class="fd-page shopping">
    <!-- 本餐和整周视图共用勾选状态 -->
    <view v-if="pendingOrder" class="switch">
      <view class="switch__tab" :class="{ 'switch__tab--on': mode === 'meal' }" @tap="switchMode('meal')">
        这一顿要买
      </view>
      <view class="switch__tab" :class="{ 'switch__tab--on': mode === 'week' }" @tap="switchMode('week')">
        这一周
      </view>
    </view>

    <view class="progress">
      <view class="progress__text">
        <text class="progress__title">{{ title }}</text>
        <text class="progress__count">已买 {{ boughtCount }}/{{ totalCount }}</text>
      </view>
      <view class="progress__bar">
        <view class="progress__inner" :style="{ width: percent + '%' }" />
      </view>
      <text class="progress__tip">{{ tip }}</text>

      <!-- 买菜回来顺手记一笔，别等做完再回想 -->
      <view v-if="pendingOrder" class="progress__money" @tap="editCost">
        <text class="progress__money-label">这顿（{{ pendingOrder.mealTypeText }}）花了</text>
        <text class="progress__money-val">
          {{ costOf(pendingOrder) > 0 ? '¥' + costOf(pendingOrder) : '还没记，点一下 ›' }}
        </text>
      </view>
    </view>

    <view v-if="!items.length" class="shopping__empty">
      <fd-empty
        :icon="mode === 'meal' ? '🥢' : '🧺'"
        :text="emptyText"
        :btn-text="mode === 'meal' ? '' : '去点一餐'"
        @action="goHome"
      />
    </view>

    <view v-for="group in groups" :key="group.category" class="group">
      <text class="group__title">{{ group.categoryName }}</text>
      <view
        v-for="item in group.items"
        :key="item.id"
        class="item"
        :class="{ 'item--done': item.checkStatus === 1, 'item--skip': item.checkStatus === 2 }"
        @tap="toggle(item)"
        @longpress="onLong(item)"
      >
        <view class="item__check">{{ item.checkStatus === 1 ? '✓' : item.checkStatus === 2 ? '—' : '' }}</view>
        <view class="item__main">
          <view class="item__line">
            <text class="item__name">{{ item.name }}</text>
            <text class="item__amount">{{ amountText(item) }}</text>
          </view>
          <!-- 本餐用量小于整周总量时显示提示 -->
          <text v-if="weekExtra(item)" class="item__week">{{ weekExtra(item) }}</text>
        </view>
        <text v-if="item.checkStatus === 2" class="item__who">家里有</text>
        <text v-else-if="item.checkedByInitial" class="item__who">{{ item.checkedByInitial }} {{ hhmm(item.checkedTime) }}</text>
      </view>
    </view>

    <view v-if="mode === 'week'" class="shopping__add" @tap="openAdd">＋ 想起来还要买点什么</view>
    <text class="shopping__hint">{{ hint }}</text>

    <!-- 加购抽屉：先挑食材，再填数量 -->
    <view v-if="addOpen" class="sheet-mask" @tap="closeAdd">
      <view class="sheet" @tap.stop>
        <view class="sheet__head">
          <text class="sheet__title">{{ picked ? '买多少' : '加什么' }}</text>
          <text class="sheet__close" @tap="closeAdd">×</text>
        </view>

        <template v-if="!picked">
          <input
            v-model="keyword"
            class="sheet__search"
            placeholder="搜食材，比如番茄"
            placeholder-class="sheet__ph"
            confirm-type="search"
            @input="onSearch"
          />
          <scroll-view scroll-y class="sheet__list">
            <view v-if="ingLoading" class="sheet__tip">在找…</view>
            <view v-else-if="!ingredients.length" class="sheet__tip">没搜到这个食材，换个说法试试</view>
            <view v-for="ing in ingredients" :key="ing.id" class="ing" @tap="pickIng(ing)">
              <text class="ing__name">{{ ing.name }}</text>
              <text class="ing__unit">{{ ing.unit || '适量' }}</text>
            </view>
          </scroll-view>
        </template>

        <template v-else>
          <view class="picked">
            <text class="picked__name">{{ picked.name }}</text>
            <text class="picked__unit">单位：{{ picked.unit || '适量' }}</text>
          </view>
          <input v-model="amount" class="sheet__search" type="digit" placeholder="填数量" placeholder-class="sheet__ph" />
          <view class="quick">
            <text v-for="n in quickAmounts" :key="n" class="quick__item" @tap="amount = String(n)">{{ n }}</text>
          </view>
          <text class="sheet__note">同一周加两次同一种食材会合并成一条，不会出现两行番茄</text>
          <view class="sheet__foot">
            <view class="fd-btn fd-btn--ghost sheet__back" @tap="picked = null">换一个</view>
            <view class="fd-btn sheet__ok" @tap="submitAdd">加进清单</view>
          </view>
        </template>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { getShoppingList, getMealShopping, checkShoppingItem, shoppingAdd, shoppingRemove, searchIngredient, orderPending, orderCost } from '@/api'

// 分组、排序都由后端给（按超市动线），前端不再自己重组
// 两个视角：这一顿（按订单算）/ 这一周（整周合并）
const mode = ref('week')
const weekList = ref(null)
const mealList = ref(null)
// 当前这一顿的待做单：买菜是在为它花钱，金额就记在它身上
const pendingOrder = ref(null)
// 首次进入时优先显示本餐清单
let modePicked = false

function costOf(o) {
  const v = Number((o && o.costAmount) || 0)
  return v > 0 ? v : 0
}

function editCost() {
  const o = pendingOrder.value
  if (!o) return
  const now = costOf(o)
  uni.showModal({
    title: '这趟买菜花了多少',
    editable: true,
    placeholderText: '只填数字，比如 68.4',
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

const list = computed(() => (mode.value === 'meal' ? mealList.value : weekList.value))
const items = computed(() => (list.value ? list.value.groups.reduce((acc, g) => acc.concat(g.items), []) : []))
const groups = computed(() => (list.value ? list.value.groups : []))

const title = computed(() => {
  if (mode.value === 'meal' && pendingOrder.value) return '这一顿 · ' + pendingOrder.value.mealTypeText
  return '本周采购'
})

const tip = computed(() => {
  if (!items.value.length) return ''
  if (percent.value === 100) return mode.value === 'meal' ? '这一顿的菜齐了，可以开火' : '全买齐了，明天不用跑菜市场'
  return mode.value === 'meal' ? '只列这一顿要用的，勾掉就少一样' : '划掉一样算一样，谁买都行'
})

const emptyText = computed(() => {
  if (mode.value === 'meal') return '这一顿没有要买的，可能菜里没填食材，或者全是家里常备的调料'
  return '这周还没下单，清单是空的'
})

const hint = computed(() =>
  mode.value === 'meal'
    ? '点一下划掉；整周要买多少写在下面一行，勾选两边同步'
    : '点一下划掉，长按可以「家里已有」或删掉自己加的'
)

// 这一顿只用一部分时，补一句整周的总量
function weekExtra(item) {
  const week = Number(item.weekAmount || 0)
  const now = Number(item.amount || 0)
  if (!(week > now)) return ''
  return `这周共 ${trimNum(week)}${item.unit || ''}`
}
const boughtCount = computed(() => items.value.filter((i) => i.checkStatus === 1).length)
// 「家里已有」的不进分母，否则永远差最后一样，进度条看着像坏了
const totalCount = computed(() => items.value.filter((i) => i.checkStatus !== 2).length)
const percent = computed(() =>
  totalCount.value ? Math.round((boughtCount.value / totalCount.value) * 100) : 0
)

/* ------------------------------------------------------------ 加购抽屉 */
const addOpen = ref(false)
const keyword = ref('')
const ingredients = ref([])
const ingLoading = ref(false)
const picked = ref(null)
const amount = ref('')
const quickAmounts = [1, 2, 3, 5, 10]
let searchTimer = null

onShow(load)

async function load() {
  await loadPending()
  // 用户手动切换视图后保留当前选择
  if (!modePicked) {
    mode.value = pendingOrder.value ? 'meal' : 'week'
    modePicked = true
  }
  await loadCurrent()
}

async function loadCurrent() {
  try {
    if (mode.value === 'meal' && pendingOrder.value) {
      mealList.value = await getMealShopping(pendingOrder.value.id)
    } else {
      weekList.value = await getShoppingList(weekStartOf(new Date()))
    }
  } catch (e) {
    if (mode.value === 'meal') mealList.value = null
    else weekList.value = null
  }
}

function switchMode(m) {
  if (mode.value === m) return
  mode.value = m
  modePicked = true
  if (m === 'meal' && !pendingOrder.value) {
    uni.showToast({ title: '这会儿没有待做的单', icon: 'none' })
    mode.value = 'week'
    return
  }
  loadCurrent()
}

/** 拿当前待做的那一单（没有就不显示记金额那一行） */
async function loadPending() {
  try {
    const arr = await orderPending()
    pendingOrder.value = arr && arr.length ? arr[0] : null
  } catch (e) {
    pendingOrder.value = null
  }
}

async function toggle(item) {
  // 勾掉的（已买 / 家里有）再点一下回到未买
  const next = item.checkStatus === 0 ? 1 : 0
  await applyCheck(item, next)
}

/** 长按：跳过的改成跳过，自己加的还能删 */
function onLong(item) {
  const isManual = item.sourceDesc === '手动添加'
  const skipLabel = item.checkStatus === 2 ? '不跳过，还是买吧' : '家里还有，跳过'
  const actions = isManual ? [skipLabel, '删掉这条（自己加的）'] : [skipLabel]
  uni.showActionSheet({
    itemList: actions,
    success: (res) => {
      if (res.tapIndex === 0) {
        applyCheck(item, item.checkStatus === 2 ? 0 : 2)
        return
      }
      if (res.tapIndex === 1) confirmRemove(item)
    }
  })
}

function confirmRemove(item) {
  uni.showModal({
    title: '删掉「' + item.name + '」？',
    content: '这条是你自己加的，删了就没了。点单带出来的食材不能删，只能用「家里还有，跳过」。',
    confirmText: '删掉',
    confirmColor: '#e2574c',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await shoppingRemove(item.id)
        uni.showToast({ title: '删了', icon: 'none' })
        load()
      } catch (e) {
        // request 层已提示
      }
    }
  })
}

async function applyCheck(item, next) {
  const before = { status: item.checkStatus, by: item.checkedByInitial, time: item.checkedTime, version: item.version }

  // 乐观更新：先动界面，再报后端
  item.checkStatus = next
  item.version = (item.version || 0) + 1
  if (next === 1) {
    item.checkedByInitial = '我'
    item.checkedTime = nowStr()
  } else {
    item.checkedByInitial = ''
    item.checkedTime = ''
  }

  try {
    const res = await checkShoppingItem({ id: item.id, checkStatus: next, version: before.version })
    // ok = false 说明对方先动过，用服务端返回的那一行覆盖，界面不能撒谎
    if (res && res.ok === false) {
      if (res.item) Object.assign(item, res.item)
      if (res.msg) uni.showToast({ title: res.msg, icon: 'none' })
      return
    }
    if (res && res.item) {
      item.version = res.item.version
      item.checkStatus = res.item.checkStatus
    }
    // #ifdef MP-WEIXIN
    if (next === 1) uni.vibrateShort({ type: 'light' })
    // #endif
  } catch (e) {
    // 失败回滚
    item.checkStatus = before.status
    item.checkedByInitial = before.by
    item.checkedTime = before.time
    item.version = before.version
  }
}

/* ------------------------------------------------------------ 加购 */

function openAdd() {
  addOpen.value = true
  picked.value = null
  keyword.value = ''
  amount.value = ''
  searchIngredients('')
}

function closeAdd() {
  addOpen.value = false
  picked.value = null
}

// 打字去搜，300ms 停手再请求，别一个字一个请求
function onSearch() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => searchIngredients(keyword.value), 300)
}

async function searchIngredients(kw) {
  ingLoading.value = true
  try {
    ingredients.value = await searchIngredient(kw)
  } catch (e) {
    ingredients.value = []
  } finally {
    ingLoading.value = false
  }
}

function pickIng(ing) {
  picked.value = ing
  amount.value = ''
}

async function submitAdd() {
  const n = Number(amount.value)
  if (!(n > 0)) {
    uni.showToast({ title: '填个数量，比如 2', icon: 'none' })
    return
  }
  if (n > 9999) {
    uni.showToast({ title: '这也太多了，分两次加吧', icon: 'none' })
    return
  }
  try {
    await shoppingAdd({
      ingredientId: picked.value.id,
      amount: n,
      unit: picked.value.unit || '适量'
    })
    uni.showToast({ title: `加了${picked.value.name}`, icon: 'none' })
    closeAdd()
    load()
  } catch (e) {
    // request 层已提示
  }
}

function amountText(item) {
  const amt = Number(item.amount || 0)
  // 「适量」这类没有具体数量的食材，后端 amount 是空，只显示单位
  return amt ? `${trimNum(amt)}${item.unit || ''}` : item.unit || '适量'
}

function trimNum(n) {
  return Number.isInteger(n) ? String(n) : String(Math.round(n * 10) / 10)
}

// 后端给的是 2026-12-09T18:32:00
function hhmm(t) {
  if (!t) return ''
  const s = String(t).replace('T', ' ')
  const idx = s.indexOf(' ')
  return idx > 0 ? s.slice(idx + 1, idx + 6) : ''
}

function weekStartOf(d) {
  const day = d.getDay() || 7
  const monday = new Date(d.getTime() - (day - 1) * 86400000)
  const pad = (n) => String(n).padStart(2, '0')
  return `${monday.getFullYear()}-${pad(monday.getMonth() + 1)}-${pad(monday.getDate())}`
}

function nowStr() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

function goHome() {
  uni.switchTab({ url: '/pages/home/index' })
}
</script>

<style lang="scss" scoped>
/* 这一顿 / 这一周 */
.switch {
  display: flex;
  background: rgba(0, 0, 0, 0.04);
  border-radius: $fd-radius-btn;
  padding: 6rpx;
  margin-bottom: $fd-gap-md;

  &__tab {
    flex: 1;
    text-align: center;
    font-size: 26rpx;
    color: $fd-text-sub;
    padding: 14rpx 0;
    border-radius: 12rpx;

    &--on {
      background: $fd-card;
      color: $fd-primary;
      font-weight: 600;
      box-shadow: $fd-shadow;
    }
  }
}

.progress {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-lg;

  &__text {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
  }

  &__title {
    font-size: 32rpx;
    font-weight: 600;
  }

  &__count {
    font-size: 26rpx;
    color: $fd-primary;
  }

  &__bar {
    height: 12rpx;
    background: #f5f0ea;
    border-radius: 8rpx;
    margin: $fd-gap-md 0 $fd-gap-sm;
    overflow: hidden;
  }

  &__inner {
    height: 100%;
    background: $fd-primary;
    border-radius: 8rpx;
    transition: width 0.25s;
  }

  &__tip {
    font-size: 22rpx;
    color: $fd-text-weak;
  }

  &__money {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-top: 16rpx;
    padding: 16rpx 20rpx;
    border-radius: 16rpx;
    background: rgba(255, 122, 69, 0.08);
  }

  &__money-label {
    font-size: 24rpx;
    color: $fd-text-sub;
  }

  &__money-val {
    font-size: 26rpx;
    font-weight: 600;
    color: $fd-primary;
  }
}

.shopping__empty {
  margin-top: 60rpx;
}

.group {
  margin-bottom: $fd-gap-md;

  &__title {
    display: block;
    font-size: 24rpx;
    color: $fd-text-weak;
    margin-bottom: $fd-gap-sm;
    padding-left: $fd-gap-xs;
  }
}

.item {
  display: flex;
  align-items: center;
  background: $fd-card;
  border-radius: $fd-radius-btn;
  padding: $fd-gap-md;
  margin-bottom: $fd-gap-sm;

  &--done {
    .item__name {
      text-decoration: line-through;
      color: $fd-text-weak;
    }
    .item__check {
      background: $fd-success;
      border-color: $fd-success;
      color: #fff;
    }
  }

  &__check {
    width: 40rpx;
    height: 40rpx;
    border-radius: 50%;
    border: 2rpx solid #d9d9d9;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 24rpx;
    color: transparent;
    margin-right: $fd-gap-md;
    flex-shrink: 0;
  }

  &__main {
    flex: 1;
    display: flex;
    flex-direction: column;
  }

  &__line {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
  }

  &__name {
    font-size: 28rpx;
  }

  &__amount {
    font-size: 24rpx;
    color: $fd-text-sub;
  }

  &__week {
    font-size: 20rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }

  &__who {
    font-size: 20rpx;
    color: $fd-text-weak;
    margin-left: $fd-gap-sm;
  }
}

.item--skip {
  opacity: 0.55;
}

.shopping {
  &__add {
    margin-top: $fd-gap-lg;
    padding: $fd-gap-md;
    text-align: center;
    border: 2rpx dashed #ffd2b8;
    border-radius: $fd-radius-btn;
    color: $fd-primary;
    font-size: 26rpx;
  }

  &__hint {
    display: block;
    text-align: center;
    font-size: 21rpx;
    color: $fd-text-weak;
    margin: $fd-gap-sm 0 $fd-gap-lg;
  }
}

/* ------------------------------------------------------------ 加购抽屉 */
.sheet-mask {
  position: fixed;
  left: 0;
  right: 0;
  top: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.35);
  z-index: 50;
  display: flex;
  align-items: flex-end;
}

.sheet {
  width: 100%;
  background: #fff;
  border-radius: 24rpx 24rpx 0 0;
  padding: $fd-gap-lg $fd-gap-lg calc(#{$fd-gap-lg} + env(safe-area-inset-bottom));

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: $fd-gap-md;
  }

  &__title {
    font-size: 30rpx;
    font-weight: 600;
  }

  &__close {
    font-size: 40rpx;
    color: $fd-text-weak;
    line-height: 1;
    padding: 0 8rpx;
  }

  &__search {
    background: #f7f4f0;
    border-radius: $fd-radius-btn;
    padding: 18rpx $fd-gap-md;
    font-size: 26rpx;
    margin-bottom: $fd-gap-md;
  }

  &__ph {
    color: $fd-text-weak;
  }

  &__list {
    max-height: 46vh;
  }

  &__tip {
    display: block;
    text-align: center;
    font-size: 24rpx;
    color: $fd-text-weak;
    padding: $fd-gap-lg 0;
  }

  &__note {
    display: block;
    font-size: 21rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-sm;
  }

  &__foot {
    display: flex;
    align-items: center;
    margin-top: $fd-gap-md;
  }

  &__back {
    flex: 1;
    margin-right: $fd-gap-md;
  }

  &__ok {
    flex: 2;
  }
}

.ing {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 22rpx $fd-gap-xs;
  border-bottom: 2rpx solid #f5f0ea;

  &__name {
    font-size: 28rpx;
  }

  &__unit {
    font-size: 22rpx;
    color: $fd-text-weak;
  }
}

.picked {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: $fd-gap-md;

  &__name {
    font-size: 30rpx;
    font-weight: 600;
  }

  &__unit {
    font-size: 22rpx;
    color: $fd-text-weak;
  }
}

.quick {
  display: flex;
  margin-top: $fd-gap-md;

  &__item {
    flex: 1;
    text-align: center;
    padding: 16rpx 0;
    margin-right: $fd-gap-sm;
    border-radius: $fd-radius-btn;
    background: #f7f4f0;
    font-size: 26rpx;
    color: $fd-text-sub;

    &:last-child {
      margin-right: 0;
    }
  }
}
</style>
