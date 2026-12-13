<template>
  <view class="detail">
    <!-- 封面 -->
    <view class="hero">
      <image v-if="dish.coverUrl" :src="mediaUrl(dish.coverUrl)" class="hero__img" mode="aspectFill" />
      <view v-else class="hero__ph">
        <text class="hero__emoji">{{ emoji }}</text>
      </view>
      <view v-if="dish.status === 2" class="hero__badge">已暂停推荐</view>
    </view>

    <view class="body">
      <!-- 标题 -->
      <view class="title-card">
        <text class="title-card__name">{{ dish.name }}</text>
        <text class="title-card__meta">{{ cookCountText }}</text>
        <view class="title-card__tags">
          <fd-tag :text="'带饭' + lunchText(dish.lunchScore)" :type="lunchType(dish.lunchScore)" />
          <fd-tag :text="spicyText(dish.spicyLevel)" />
          <fd-tag :text="meatText(dish.meatType)" />
          <fd-tag :text="'蔬菜' + ratioText(dish.veggieRatio)" />
          <fd-tag :text="methodText(dish.cookingMethod)" />
          <fd-tag :text="'油' + oilText(dish.oilLevel)" />
        </view>
        <view v-if="tasteList.length" class="title-card__tastes">
          <text v-for="t in tasteList" :key="t" class="taste">{{ t }}</text>
        </view>
      </view>

      <!-- 耗时 -->
      <view class="card">
        <view class="card__head">
          <text class="card__title">这道菜的时间</text>
          <text class="card__hint">{{ comparedText }}</text>
        </view>
        <view class="times">
          <view class="times__item">
            <text class="times__num">{{ dish.estimateMinutes }}</text>
            <text class="times__label">预估分钟</text>
          </view>
          <view class="times__item">
            <text class="times__num">{{ prepMinutes }}</text>
            <text class="times__label">实测备菜</text>
          </view>
          <view class="times__item">
            <text class="times__num">{{ cookMinutes }}</text>
            <text class="times__label">实测烹饪</text>
          </view>
        </view>
        <text v-if="dish.canPrepAhead === 1" class="times__tip">可以提前一晚做好，第二天带走</text>
      </view>

      <!-- 适合哪一餐 -->
      <view class="card">
        <view class="card__head">
          <text class="card__title">适合哪一餐</text>
        </view>
        <view class="meals">
          <view
            v-for="m in MEALS"
            :key="m.bit"
            class="meal"
            :class="{ 'meal--on': hasMeal(m.bit) }"
          >
            {{ m.label }}
          </view>
        </view>
      </view>

      <!-- 食材 -->
      <view class="card">
        <view class="card__head">
          <text class="card__title">要买的</text>
          <text class="card__hint">{{ servings }} 人份</text>
        </view>
        <view v-for="(ing, i) in dish.ingredients" :key="i" class="ing">
          <text class="ing__name">{{ ing.name }}</text>
          <text class="ing__amount">{{ amountText(ing) }}</text>
        </view>
        <view v-if="!dish.ingredients || !dish.ingredients.length" class="ing__empty">
          还没填食材，去编辑里加两样
        </view>
      </view>

      <!-- 怎么做：不内置教程，复制菜名去搜 -->
      <view class="card">
        <view class="card__head">
          <text class="card__title">怎么做</text>
          <text class="card__hint">不内置教程</text>
        </view>
        <text class="search__tip">复制菜名或食材清单，在常用平台搜索烹饪方法。</text>
        <view class="search__btns">
          <view class="search__btn" @tap="copyName">复制菜名</view>
          <view class="search__btn search__btn--ghost" @tap="copyWithIngredients">连食材一起复制</view>
        </view>
        <text class="search__hint">可按当前份数复制食材用量</text>
      </view>

      <!-- 底部操作 -->
      <view class="actions">
        <view class="fd-btn fd-btn--ghost actions__side" @tap="openMore">⋯</view>
        <view class="fd-btn fd-btn--ghost actions__edit" @tap="goEdit">{{ dish.template ? '复制编辑' : '编辑' }}</view>
        <view class="fd-btn actions__main" @tap="goOrder">就点这道</view>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { getDishDetail, updateDishStatus } from '@/api'
import { mediaUrl } from '@/utils/request'

const MEALS = [
  { label: '早餐', bit: 1 },
  { label: '午餐', bit: 2 },
  { label: '晚餐', bit: 4 },
  { label: '夜宵', bit: 8 }
]

const dishId = ref(0)
const dish = ref({})
const servings = ref(1)

const emoji = computed(() => {
  if (dish.value.meatType === 1) return '🥦'
  if (dish.value.meatType === 3) return '🍖'
  return '🍳'
})

const tasteList = computed(() => {
  const t = dish.value.tasteTags
  if (!t) return []
  return Array.isArray(t) ? t : String(t).split(',').filter(Boolean)
})

const prepMinutes = computed(() => Math.round((dish.value.avgPrepSeconds || 0) / 60))
const cookMinutes = computed(() => Math.round((dish.value.avgCookSeconds || 0) / 60))

const actualMinutes = computed(() => prepMinutes.value + cookMinutes.value)

const comparedText = computed(() => {
  const est = dish.value.estimateMinutes || 0
  const act = actualMinutes.value
  if (!act || !est) return '还没实测数据'
  const diff = est - act
  if (diff > 2) return `实测比预估快 ${diff} 分钟`
  if (diff < -2) return `实测比预估慢 ${Math.abs(diff)} 分钟`
  return '实测和预估差不多'
})

const cookCountText = computed(() => {
  const c = dish.value.cookCount || 0
  if (!c) return '还没做过，第一次会记账'
  const last = dish.value.lastCookDate ? `，最近 ${shortDate(dish.value.lastCookDate)}` : ''
  return `做过 ${c} 次${last}`
})

onLoad((q) => {
  dishId.value = Number(q.id || 0)
})

onShow(load)

async function load() {
  if (!dishId.value) return
  try {
    const d = await getDishDetail(dishId.value)
    dish.value = d
    servings.value = d.defaultServings || 1
    uni.setNavigationBarTitle({ title: d.name || '菜谱详情' })
  } catch (e) {
    uni.showToast({ title: '没读到这道菜', icon: 'none' })
  }
}

function hasMeal(bit) {
  return ((dish.value.mealTimeMask || 0) & bit) === bit
}

function amountText(ing) {
  if (ing.unit === '适量') return '适量'
  const n = Number(ing.amount || 0) * servings.value
  return `${n}${ing.unit}`
}

// 通过剪贴板导出搜索关键词，无需依赖第三方平台。
function copyName() {
  copy(`${dish.value.name || ''} 做法`, '菜名已复制')
}

function copyWithIngredients() {
  const lines = (dish.value.ingredients || []).map((i) => `${i.name} ${amountText(i)}`)
  const text = `${dish.value.name || ''} 做法\n食材：${lines.join('、') || '（还没填）'}`
  copy(text, '菜名和食材已复制')
}

function copy(text, tip) {
  uni.setClipboardData({
    data: text,
    // 提示复制内容的类型
    success() {
      setTimeout(() => uni.showToast({ title: `${tip}`, icon: 'none' }), 300)
    }
  })
}

function openMore() {
  const isPaused = dish.value.status === 2
  // 公用模板只允许复制名称。
  const items = dish.value.template
    ? ['复制菜名']
    : [isPaused ? '恢复推荐' : '暂停推荐', '归档这道菜']
  uni.showActionSheet({
    itemList: items,
    success(res) {
      if (dish.value.template) return copyName()
      if (res.tapIndex === 0) changeStatus(isPaused ? 1 : 2)
      else archive()
    }
  })
}

async function changeStatus(status) {
  try {
    await updateDishStatus(dishId.value, status)
    dish.value.status = status
    uni.showToast({ title: status === 2 ? '先不推它了' : '恢复了', icon: 'none' })
  } catch (e) {
    // request 层已提示
  }
}

// 通过归档保留历史订单对菜谱的引用。
function archive() {
  uni.showModal({
    title: `归档「${dish.value.name}」？`,
    content: '归档后不再显示在常用菜谱中，历史订单和烹饪记录将保留，可在已归档列表中恢复。',
    confirmText: '归档',
    confirmColor: '#c0392b',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await updateDishStatus(dishId.value, 3)
        uni.showToast({ title: '已归档', icon: 'none' })
        setTimeout(() => uni.navigateBack(), 600)
      } catch (e) {
        // request 层已提示
      }
    }
  })
}

function goEdit() {
  uni.navigateTo({ url: `/pages/dish/edit?id=${dishId.value}` })
}

function goOrder() {
  uni.navigateTo({
    url: `/pages/order/confirm?dishId=${dishId.value}&dishName=${encodeURIComponent(dish.value.name || '')}&minutes=${dish.value.estimateMinutes || 0}`
  })
}

/* 文案 */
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
function ratioText(v) {
  return { 1: '低', 2: '中', 3: '高' }[v] || '中'
}
function oilText(v) {
  return { 1: '少', 2: '中', 3: '多' }[v] || '中'
}
function methodText(v) {
  return ['蒸', '煮', '炒', '煎', '炸', '烤', '凉拌', '炖', '焖', '烧', '卤'][v - 1] || '炒'
}
function shortDate(d) {
  const [, m, day] = String(d).split('-')
  return `${Number(m)}月${Number(day)}日`
}
</script>

<style lang="scss" scoped>
.hero {
  position: relative;
  height: 420rpx;
  background: #fff3e8;

  &__img {
    width: 100%;
    height: 100%;
  }

  &__ph {
    height: 100%;
    display: flex;
    align-items: center;
    justify-content: center;
  }

  &__emoji {
    font-size: 160rpx;
  }

  &__badge {
    position: absolute;
    right: $fd-gap-lg;
    top: $fd-gap-lg;
    background: rgba(0, 0, 0, 0.5);
    color: #fff;
    font-size: 22rpx;
    padding: 8rpx 20rpx;
    border-radius: $fd-radius-tag;
  }
}

.body {
  padding: $fd-gap-lg;
  margin-top: -40rpx;
  position: relative;
}

.title-card {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-lg;

  &__name {
    display: block;
    font-size: 40rpx;
    font-weight: 600;
  }

  &__meta {
    display: block;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-xs;
  }

  &__tags {
    margin-top: $fd-gap-md;
  }

  &__tastes {
    margin-top: $fd-gap-sm;
  }
}

.taste {
  display: inline-block;
  font-size: 22rpx;
  color: $fd-primary;
  background: #fff3e8;
  border-radius: $fd-radius-tag;
  padding: 4rpx 14rpx;
  margin-right: $fd-gap-xs;
}

.card {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
  padding: $fd-gap-lg;
  margin-bottom: $fd-gap-lg;

  &__head {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    margin-bottom: $fd-gap-md;
  }

  &__title {
    font-size: 30rpx;
    font-weight: 600;
  }

  &__hint {
    font-size: 22rpx;
    color: $fd-text-sub;
  }
}

.times {
  display: flex;
  justify-content: space-between;

  &__item {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
  }

  &__num {
    font-size: 44rpx;
    font-weight: 600;
    color: $fd-primary;
  }

  &__label {
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: 4rpx;
  }

  &__tip {
    display: block;
    font-size: 22rpx;
    color: $fd-text-sub;
    margin-top: $fd-gap-md;
    padding-top: $fd-gap-md;
    border-top: 2rpx solid $fd-line;
  }
}

.meals {
  display: flex;
  gap: $fd-gap-sm;
}

.meal {
  padding: 12rpx 26rpx;
  border-radius: $fd-radius-tag;
  background: #f7f7f7;
  font-size: 24rpx;
  color: $fd-text-weak;

  &--on {
    background: $fd-good-bg;
    color: $fd-good-fg;
    font-weight: 500;
  }
}

.ing {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: $fd-gap-sm 0;
  border-bottom: 2rpx solid $fd-line;

  &:last-child {
    border-bottom: none;
  }

  &__name {
    font-size: 28rpx;
  }

  &__amount {
    font-size: 26rpx;
    color: $fd-text-sub;
  }

  &__empty {
    font-size: 24rpx;
    color: $fd-text-weak;
    padding: $fd-gap-md 0;
  }
}

.search {
  &__tip {
    display: block;
    font-size: 24rpx;
    line-height: 1.7;
    color: $fd-text-sub;
  }

  &__btns {
    display: flex;
    gap: $fd-gap-sm;
    margin-top: $fd-gap-md;
  }

  &__btn {
    flex: 1;
    text-align: center;
    padding: 20rpx 0;
    border-radius: $fd-radius-btn;
    background: $fd-primary;
    color: #fff;
    font-size: 27rpx;

    &--ghost {
      background: rgba(255, 122, 69, 0.1);
      color: $fd-primary;
    }
  }

  &__hint {
    display: block;
    font-size: 21rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-sm;
  }
}

.actions {
  display: flex;
  gap: $fd-gap-sm;
  padding-top: $fd-gap-md;
  padding-bottom: $fd-gap-xl;

  &__side {
    width: 88rpx;
    flex-shrink: 0;
  }

  &__edit {
    width: 160rpx;
    flex-shrink: 0;
  }

  &__main {
    flex: 1;
  }
}
</style>
