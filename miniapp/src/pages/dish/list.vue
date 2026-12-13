<template>
  <view class="fd-page list" :class="{ 'list--picking': orderMode }">
    <view v-if="pickMode" class="pickbar">
      <text class="pickbar__text">{{ pickTip }}</text>
    </view>

    <!-- 菜谱搜索与快速新建 -->
    <view v-if="!onlyArchived" class="topbar">
      <view class="topbar__search">
        <text class="topbar__icon">🔍</text>
        <input
          class="topbar__input"
          v-model="keyword"
          placeholder="搜菜名，番茄、鸡、土豆丝…"
          placeholder-class="topbar__ph"
          confirm-type="search"
          @input="onKeyword"
        />
        <text v-if="keyword" class="topbar__clear" @tap="clearKeyword">✕</text>
      </view>
      <view class="topbar__add" @tap="goQuickAdd">＋ 随手记</view>
    </view>

    <view v-if="onlyArchived" class="archbar">
      <text class="archbar__back" @tap="closeArchived">‹ 回菜谱</text>
      <text class="archbar__title">已归档 · {{ archivedCount }} 道</text>
    </view>

    <!-- 我家的 / 公用推荐：公用库只读，想要就「加进我家」 -->
    <view v-if="!pickMode && !orderMode && !onlyArchived" class="tabs">
      <view class="tab" :class="{ 'tab--on': tab === 'mine' }" @tap="switchTab('mine')">
        我家的<text v-if="mineTotal !== null" class="tab__n">{{ mineTotal }}</text>
      </view>
      <view class="tab" :class="{ 'tab--on': tab === 'lib' }" @tap="switchTab('lib')">
        公用推荐<text v-if="libTotal !== null" class="tab__n">{{ libTotal }}</text>
      </view>
    </view>

    <view v-if="loading" class="list__loading">在翻菜谱…</view>

    <view v-else-if="!dishes.length">
      <!-- 无匹配结果时提供新建入口 -->
      <fd-empty
        :icon="keyword ? '🔍' : tab === 'lib' ? '📚' : '📖'"
        :text="emptyText"
        :btn-text="emptyBtnText"
        @action="emptyAction"
      />
    </view>

    <view v-else>
      <text v-if="tab === 'lib' && !pickMode" class="list__libtip">
        公用推荐是大家共用的底子，只能看不能改。想要的点「加进我家」，改起来才不影响别人。
      </text>

      <view
        v-for="d in dishes"
        :key="d.id"
        class="row"
        :class="{ 'row--on': orderMode && pickedIds.includes(d.id) }"
        @tap="onOpen(d)"
        @longpress="onLong(d)"
      >
        <view v-if="orderMode" class="row__check" :class="{ 'row__check--on': pickedIds.includes(d.id) }" />
        <view class="row__left">
          <text class="row__name">{{ d.name }}</text>
          <view class="row__tags">
            <fd-tag v-if="dupNames[d.name.trim()] > 1" text="重名" type="warn" />
            <fd-tag v-if="pickMode && d.template" text="公用" />
            <fd-tag :text="'带饭' + lunchText(d.lunchScore)" :type="lunchType(d.lunchScore)" />
            <fd-tag :text="d.estimateMinutes + '分钟'" />
            <fd-tag :text="meatText(d.meatType)" />
          </view>
        </view>
        <text v-if="onlyArchived" class="row__take" @tap.stop="restoreOne(d)">恢复</text>
        <text v-else-if="tab === 'lib' && !orderMode && !pickMode" class="row__take" @tap.stop="importOne(d)">
          加进我家
        </text>
        <text v-else-if="!orderMode" class="row__arrow">{{ pickMode ? '选它' : '›' }}</text>
      </view>

      <text v-if="!onlyArchived && !pickMode && !orderMode" class="list__hint">{{ tab === 'mine' ? '长按可复制菜名或归档菜谱' : '长按可复制菜名或隐藏模板' }}</text>
      <view v-if="!onlyArchived && !pickMode && !orderMode && tab === 'mine'" class="fd-btn list__add" @tap="onAdd">＋ 添加一道</view>
      <view v-if="!onlyArchived && !pickMode && !orderMode && tab === 'mine'" class="fd-btn fd-btn--ghost list__order" @tap="startOrder">
        从菜谱库选今天吃的
      </view>

      <text v-if="!onlyArchived && tab === 'lib' && hiddenCount > 0 && !pickMode" class="list__restore" @tap="restoreAll">
        已隐藏 {{ hiddenCount }} 道 · 全部恢复
      </text>
    </view>
    <text v-if="!onlyArchived && tab === 'mine' && archivedCount > 0 && !pickMode" class="list__restore" @tap="openArchived">
      已归档 {{ archivedCount }} 道 · 查看与恢复
    </text>

    <!-- 多选点单：底部结算条，选了才亮 -->
    <view v-if="orderMode" class="bottombar">
      <view class="bottombar__left">
        <text class="bottombar__count">已选 {{ pickedIds.length }} 道</text>
        <text class="bottombar__tip">{{ pickedIds.length ? '一餐最多 3 道' : '点菜名选中，可以多选' }}</text>
      </view>
      <view class="bottombar__btn" :class="{ 'is-off': !pickedIds.length }" @tap="goConfirm">去点单</view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow, onLoad } from '@dcloudio/uni-app'
import { dedupeByName, getDishList, orderAddDish, orderReplace, importDish, hideDish, showAllDishes, getHiddenDishCount, updateDishStatus } from '@/api'

const dishes = ref([])
const loading = ref(false)

const dupNames = computed(() => {
  const map = Object.create(null)
  if (tab.value !== 'mine' || pickMode.value || onlyArchived.value) return map
  dishes.value.forEach((d) => {
    const n = (d.name || '').trim()
    if (n) map[n] = (map[n] || 0) + 1
  })
  return map
})

// 两个库：我家的（可改可归档）/ 公用推荐（只读，想要就复制一份）
const tab = ref('mine')
const mineTotal = ref(null)
const libTotal = ref(null)
const hiddenCount = ref(0)

// pick 模式：从首页待做订单点「加一道 / 换一道」进来，点菜直接生效而不是进详情
const pickMode = ref('')
const orderId = ref(0)
const orderDishId = ref(0)
const fromName = ref('')

// 多选点单：从「今天吃什么 → 从菜谱库选」进来，勾几道一起去点单确认页
const orderMode = ref(false)
const pickedIds = ref([])
const MAX_DISHES = 3

// 顶部搜索：300ms 防抖，直接打后端 keyword（它会模糊匹配菜名）
const keyword = ref('')
let searchTimer = null
// 家庭菜谱无匹配时展示公用库的匹配数量
const libHit = ref(0)
// 家庭菜谱为空时默认展示公用推荐
let autoSwitched = false
const onlyArchived = ref(false)
const archivedCount = ref(0)

const emptyText = computed(() => {
  if (onlyArchived.value) return '暂无归档菜谱'
  if (keyword.value) {
    if (libHit.value > 0) return `我家的没搜到「${keyword.value}」，公用推荐里有 ${libHit.value} 道`
    const scope = pickMode.value ? '菜谱库' : tab.value === 'lib' ? '公用库' : '我家'
    return `${scope}里没搜到「${keyword.value}」`
  }
  return tab.value === 'lib' ? '公用库里没剩几道了，先去恢复几道' : '我家还没菜谱，先记一道会做的'
})

const emptyBtnText = computed(() => {
  if (onlyArchived.value) return '回菜谱'
  if (keyword.value) return libHit.value > 0 ? '去公用推荐看' : '随手记这道菜'
  return tab.value === 'lib' ? '全部恢复' : '添加菜品'
})

function emptyAction() {
  if (onlyArchived.value) return closeArchived()
  if (keyword.value) {
    if (libHit.value > 0) {
      tab.value = 'lib'
      libHit.value = 0
      return load()
    }
    return goQuickAdd()
  }
  if (tab.value === 'lib') return restoreAll()
  onAdd()
}

const pickTip = computed(() =>
  pickMode.value === 'replace'
    ? `选一道替换「${fromName.value || '这道菜'}」`
    : '选一道加到这一餐里'
)

onLoad((q) => {
  pickMode.value = q.pick || ''
  orderMode.value = q.pick === 'order'
  orderId.value = Number(q.orderId || 0)
  orderDishId.value = Number(q.orderDishId || 0)
  fromName.value = decodeURIComponent(q.from || '')
  if (pickMode.value) {
    uni.setNavigationBarTitle({ title: pickMode.value === 'replace' ? '换一道' : pickMode.value === 'order' ? '选今天吃的' : '加一道' })
  }
})

onShow(async () => {
  const addedId = Number(uni.getStorageSync('fd_dish_added') || 0)
  if (addedId) {
    uni.removeStorageSync('fd_dish_added')
    clearTimeout(searchTimer)
    keyword.value = ''
    tab.value = 'mine'
  }
  await load(addedId)
  if (!addedId) return
  pinToTop(addedId)
  if (orderMode.value && dishes.value.some((d) => d.id === addedId)
      && !pickedIds.value.includes(addedId) && pickedIds.value.length < MAX_DISHES) {
    pickedIds.value.push(addedId)
  }
})

async function load(addedId = 0) {
  loading.value = true
  try {
    // 模板菜 60 道 + 自己家的几道，一次拉够，省得再写滚动加载
    // 多选/加菜模式要两库都看得到，这两条路径干脆不带 scope（不能传 undefined，
    // 会被拼成字符串 "undefined"，后端按 Integer 转就 500）
    const params = { pageNum: 1, pageSize: 200 }
    if (onlyArchived.value) {
      // 归档只看自己家的，后端按 status=3 精确查
      params.scope = 1
      params.status = 3
    } else if (!pickMode.value) {
      params.scope = tab.value === 'mine' ? 1 : 2
    }
    if (keyword.value.trim()) params.keyword = keyword.value.trim()
    const res = await getDishList(params)
    // 后端 PageResult 契约是 { total, list }
    const list = res?.list || []
    // 管理页保留所有记录，仅在混合选菜时去重。
    dishes.value = pickMode.value ? dedupeByName(list, addedId) : list
    if (onlyArchived.value) archivedCount.value = res?.total ?? 0
    else if (tab.value === 'mine') mineTotal.value = res?.total ?? 0
    else libTotal.value = res?.total ?? 0

    // 在公用库中补充检索
    libHit.value = 0
    if (keyword.value.trim() && !dishes.value.length && tab.value === 'mine' && !pickMode.value) {
      try {
        const lib = await getDishList({ pageNum: 1, pageSize: 1, scope: 2, keyword: keyword.value.trim() })
        libHit.value = lib?.total || 0
      } catch (e) {
        libHit.value = 0
      }
    }
  } catch (e) {
    dishes.value = []
  } finally {
    loading.value = false
  }
  if (!pickMode.value) loadCounts()
}

// 两个 tab 的数量和被隐藏的数量，都是轻请求（pageSize=1 只为拿 total）
async function loadCounts() {
  try {
    const [mine, lib, hid, archived] = await Promise.all([
      getDishList({ pageNum: 1, pageSize: 1, scope: 1 }),
      getDishList({ pageNum: 1, pageSize: 1, scope: 2 }),
      getHiddenDishCount(),
      getDishList({ pageNum: 1, pageSize: 1, scope: 1, status: 3 })
    ])
    mineTotal.value = mine?.total ?? 0
    libTotal.value = lib?.total ?? 0
    hiddenCount.value = hid?.count ?? 0
    archivedCount.value = archived?.total ?? 0

    // 尚无家庭菜谱时展示公用推荐，保留已有归档的恢复入口
    if (!autoSwitched && tab.value === 'mine' && !onlyArchived.value && !pickMode.value && !keyword.value.trim()
        && mineTotal.value === 0 && archivedCount.value === 0 && libTotal.value > 0) {
      autoSwitched = true
      tab.value = 'lib'
      load()
    }
  } catch (e) {
    // 数量拿不到不影响看列表
  }
}

function switchTab(t) {
  if (tab.value === t) return
  onlyArchived.value = false
  tab.value = t
  load()
}

function openArchived() {
  clearTimeout(searchTimer)
  onlyArchived.value = true
  keyword.value = ''
  load()
}

function closeArchived() {
  onlyArchived.value = false
  load()
}

// 归档仅更新状态，保留历史引用。
function archiveOne(d) {
  uni.showModal({
    title: `归档「${d.name}」？`,
    content: '归档后不再显示在常用菜谱中，历史订单和烹饪记录将保留，可在已归档列表中恢复。',
    confirmText: '归档',
    confirmColor: '#c0392b',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await updateDishStatus(d.id, 3)
        uni.showToast({ title: '已归档', icon: 'none' })
        dishes.value = dishes.value.filter((x) => x.id !== d.id)
        mineTotal.value = Math.max(0, (mineTotal.value ?? 1) - 1)
        archivedCount.value += 1
      } catch (e) {
        // request 层已提示
      }
    }
  })
}

async function restoreOne(d) {
  try {
    await updateDishStatus(d.id, 1)
    uni.showToast({ title: '已恢复', icon: 'none' })
    dishes.value = dishes.value.filter((x) => x.id !== d.id)
    archivedCount.value = Math.max(0, archivedCount.value - 1)
    loadCounts()
  } catch (e) {
    // request 层已提示
  }
}

// 输入就搜，不用按回车；清掉输入回到全量
function onKeyword() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => load(), 300)
}

function clearKeyword() {
  keyword.value = ''
  load()
}

// 公用菜拿一份到自己家，之后改它、归档都只影响自己家
// 已经拿过一次的，后端会返回原来那道（created=false），不能再复制一份同名的出来
async function importOne(d) {
  try {
    const res = await importDish(d.id)
    if (res && res.created === false) {
      uni.showToast({ title: `我家已经有「${res.name || d.name}」了`, icon: 'none' })
    } else {
      uni.showToast({ title: `「${d.name}」加进我家了`, icon: 'none' })
    }
    tab.value = 'mine'
    await load()
    pinToTop(res?.id || d.id)
  } catch (e) {
    // request 层已提示
  }
}

// 将刚保存或导入的菜谱置顶。
function pinToTop(id) {
  const i = dishes.value.findIndex((d) => Number(d.id) === Number(id))
  if (i > 0) dishes.value.unshift(dishes.value.splice(i, 1)[0])
}

function onLong(d) {
  if (onlyArchived.value) return
  if (pickMode.value || orderMode.value) {
    copySearch(d)
    return
  }
  if (tab.value === 'mine') {
    uni.showActionSheet({
      itemList: ['复制菜名', '归档这道菜'],
      success: (res) => {
        if (res.tapIndex === 1) archiveOne(d)
        else copySearch(d)
      }
    })
    return
  }
  uni.showActionSheet({
    itemList: ['加进我家', '不想看到这道', '复制菜名'],
    success: (res) => {
      if (res.tapIndex === 0) importOne(d)
      else if (res.tapIndex === 1) hideOne(d)
      else copySearch(d)
    }
  })
}

function hideOne(d) {
  uni.showModal({
    title: `不显示「${d.name}」？`,
    content: '只是你自己家看不到它，别人家的公用库不受影响。想恢复随时能全部恢复。',
    confirmText: '不显示',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await hideDish(d.id)
        uni.showToast({ title: '已隐藏，可在下面恢复', icon: 'none' })
        load()
      } catch (e) {
        // request 层已提示
      }
    }
  })
}

async function restoreAll() {
  try {
    const r = await showAllDishes()
    uni.showToast({ title: `恢复了 ${r?.restored ?? 0} 道`, icon: 'none' })
    load()
  } catch (e) {
    // request 层已提示
  }
}

function onAdd() {
  uni.navigateTo({ url: '/pages/dish/edit?back=list' })
}

async function onOpen(d) {
  if (onlyArchived.value) return
  if (orderMode.value) {
    togglePick(d)
    return
  }
  if (!pickMode.value) {
    uni.navigateTo({ url: `/pages/dish/detail?id=${d.id}` })
    return
  }
  if (loading.value) return
  loading.value = true
  try {
    if (pickMode.value === 'replace') {
      await orderReplace({ orderDishId: orderDishId.value, newDishId: d.id })
      uni.showToast({ title: `换成${d.name}，要重新接单`, icon: 'none' })
    } else {
      await orderAddDish({ orderId: orderId.value, dishId: d.id, source: 1 })
      uni.showToast({ title: `加了${d.name}`, icon: 'none' })
    }
    setTimeout(() => uni.navigateBack(), 600)
  } catch (e) {
    // request 层已提示
  } finally {
    loading.value = false
  }
}

/* ------------------------------------------------ 多选点单 */

// 随手记一道：只在编辑页填名字，存完（onShow 会重载）还能接着选
// 搜过的话把搜索词带过去当菜名；带着「回来怎么用」的上下文，记完才能直接接上
function goQuickAdd() {
  const kw = keyword.value.trim()
  const parts = ['quick=1']
  if (kw) parts.push('name=' + encodeURIComponent(kw))
  if (orderMode.value) {
    parts.push('back=pick')
  } else if (pickMode.value === 'add' && orderId.value) {
    parts.push('back=add', 'orderId=' + orderId.value)
  } else {
    parts.push('back=list')
  }
  uni.navigateTo({ url: '/pages/dish/edit?' + parts.join('&') })
}

function startOrder() {
  orderMode.value = true
  pickMode.value = 'order'
  pickedIds.value = []
  uni.setNavigationBarTitle({ title: '选今天吃的' })
}

function togglePick(d) {
  const i = pickedIds.value.indexOf(d.id)
  if (i >= 0) {
    pickedIds.value.splice(i, 1)
    return
  }
  if (pickedIds.value.length >= MAX_DISHES) {
    uni.showToast({ title: `一餐最多 ${MAX_DISHES} 道，先去掉一道`, icon: 'none' })
    return
  }
  pickedIds.value.push(d.id)
}

// 去确认页一次带齐菜名和预估耗时，省得那边再查一遍
function goConfirm() {
  if (!pickedIds.value.length) {
    uni.showToast({ title: '先选一道', icon: 'none' })
    return
  }
  const picked = dishes.value.filter((d) => pickedIds.value.includes(d.id))
  const names = picked.map((d) => d.name).join(',')
  const minutes = picked.reduce((sum, d) => sum + (d.estimateMinutes || 0), 0)
  uni.navigateTo({
    url: `/pages/order/confirm?dishIds=${pickedIds.value.join(',')}&dishNames=${encodeURIComponent(names)}&minutes=${minutes}&source=1`
  })
}

/** 长按复制菜名 */
function copySearch(d) {
  uni.setClipboardData({
    data: `${d.name} 做法`,
    success() {
      setTimeout(() => uni.showToast({ title: '菜名已复制', icon: 'none' }), 300)
    }
  })
}

function lunchText(s) {
  return { 1: '差', 2: '良', 3: '优' }[s] || '良'
}
function lunchType(s) {
  return { 1: 'poor', 2: 'fair', 3: 'good' }[s] || 'fair'
}
function meatText(m) {
  return { 1: '纯素', 2: '半荤', 3: '纯荤' }[m] || '半荤'
}
</script>

<style lang="scss" scoped>
.pickbar {
  background: rgba(255, 122, 69, 0.1);
  border-radius: $fd-radius-btn;
  padding: $fd-gap-sm $fd-gap-md;
  margin-bottom: $fd-gap-md;

  &__text {
    font-size: 24rpx;
    color: $fd-primary;
  }
}

/* 已归档菜谱 */
.archbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: $fd-gap-md;

  &__back {
    font-size: 26rpx;
    color: $fd-primary;
  }

  &__title {
    font-size: 24rpx;
    color: $fd-text-weak;
  }
}

/* 顶部：搜索框 + 随手记，固定在内容最前面 */
.topbar {
  display: flex;
  align-items: center;
  margin-bottom: $fd-gap-md;

  &__search {
    flex: 1;
    display: flex;
    align-items: center;
    height: 76rpx;
    padding: 0 20rpx;
    background: #fff;
    border-radius: $fd-radius-btn;
    border: 1rpx solid rgba(0, 0, 0, 0.06);
  }

  &__icon {
    font-size: 26rpx;
    margin-right: 10rpx;
    opacity: 0.7;
  }

  &__input {
    flex: 1;
    height: 76rpx;
    font-size: 27rpx;
    color: $fd-text;
  }

  &__ph {
    color: $fd-text-weak;
    font-size: 26rpx;
  }

  &__clear {
    font-size: 24rpx;
    color: $fd-text-weak;
    padding: 0 6rpx 0 12rpx;
  }

  &__add {
    margin-left: 16rpx;
    height: 76rpx;
    padding: 0 22rpx;
    display: flex;
    align-items: center;
    border-radius: $fd-radius-btn;
    background: rgba(255, 122, 69, 0.12);
    color: $fd-primary;
    font-size: 26rpx;
    font-weight: 600;
  }
}

.list {
  &--picking {
    padding-bottom: 200rpx;
  }

  &__loading {
    text-align: center;
    color: $fd-text-weak;
    font-size: 26rpx;
    padding-top: 120rpx;
  }

  &__add {
    margin-top: $fd-gap-lg;
    background: transparent;
    border: 2rpx dashed #ffd2b8;
    color: $fd-primary;
  }

  &__order {
    margin-top: $fd-gap-sm;
    background: transparent;
    color: $fd-text-sub;
  }

  &__libtip {
    display: block;
    font-size: 21rpx;
    color: $fd-text-weak;
    line-height: 1.6;
    margin-bottom: $fd-gap-md;
  }

  &__restore {
    display: block;
    text-align: center;
    font-size: 23rpx;
    color: $fd-text-sub;
    padding: $fd-gap-md 0;
    margin-top: $fd-gap-sm;
  }

  &__hint {
    display: block;
    text-align: center;
    font-size: 21rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-lg;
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
  margin-bottom: $fd-gap-md;
  border: 2rpx solid transparent;

  &--on {
    border-color: $fd-primary;
  }

  &__check {
    width: 36rpx;
    height: 36rpx;
    border-radius: 50%;
    border: 2rpx solid #ddd;
    margin-right: $fd-gap-md;
    flex-shrink: 0;

    &--on {
      border-color: $fd-primary;
      background: $fd-primary;
      box-shadow: inset 0 0 0 7rpx #fff;
    }
  }

  &__left {
    flex: 1;
  }

  &__name {
    display: block;
    font-size: 30rpx;
    font-weight: 600;
    margin-bottom: $fd-gap-sm;
  }

  &__arrow {
    color: $fd-text-weak;
    font-size: 32rpx;
  }

  &__take {
    font-size: 23rpx;
    color: $fd-primary;
    padding: 8rpx 20rpx;
    border-radius: 999rpx;
    border: 2rpx solid #ffd2b8;
    flex-shrink: 0;
  }
}

.tabs {
  display: flex;
  background: $fd-card;
  border-radius: $fd-radius-btn;
  padding: 6rpx;
  margin-bottom: $fd-gap-md;
  box-shadow: $fd-shadow;
}

.tab {
  flex: 1;
  text-align: center;
  padding: 16rpx 0;
  font-size: 26rpx;
  color: $fd-text-sub;
  border-radius: $fd-radius-btn;
  transition: all 0.2s;

  &--on {
    background: $fd-primary;
    color: #fff;
    font-weight: 600;
  }

  &__n {
    font-size: 20rpx;
    margin-left: 8rpx;
    opacity: 0.75;
  }
}

.bottombar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  box-shadow: 0 -6rpx 24rpx rgba(0, 0, 0, 0.06);
  padding: $fd-gap-md $fd-gap-lg calc(#{$fd-gap-md} + env(safe-area-inset-bottom));

  &__count {
    display: block;
    font-size: 28rpx;
    font-weight: 600;
  }

  &__tip {
    display: block;
    font-size: 21rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }

  &__btn {
    padding: 18rpx 52rpx;
    border-radius: $fd-radius-btn;
    background: $fd-primary;
    color: #fff;
    font-size: 28rpx;

    &.is-off {
      background: #ffd9c6;
    }
  }
}
</style>
