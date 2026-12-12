<template>
  <view class="fd-page taste">
    <text class="lead">家里不吃的、辣到哪，都记在这。选菜、随机、推荐都按这个筛。</text>

    <!-- 辣度上限 -->
    <view class="card">
      <view class="card__head">
        <text class="card__title">家里能吃多辣</text>
        <text class="card__hint">{{ spicyText(spicyLimit) }}</text>
      </view>
      <view class="chips">
        <view
          v-for="(label, i) in SPICY"
          :key="i"
          class="chip"
          :class="{ 'chip--on': spicyLimit === i }"
          @tap="spicyLimit = i"
        >{{ label }}</view>
      </view>
      <text class="tip">超过这个辣度的菜，推荐和随机都不会给你</text>
    </view>

    <!-- 我自己的辣度 -->
    <view class="card">
      <view class="card__head">
        <text class="card__title">个人辣度上限</text>
        <text class="card__hint">可以比家里更能吃辣</text>
      </view>
      <view class="chips">
        <view class="chip" :class="{ 'chip--on': mySpicyLimit === -1 }" @tap="mySpicyLimit = -1">
          跟家里一样
        </view>
        <view
          v-for="(label, i) in SPICY"
          :key="i"
          class="chip"
          :class="{ 'chip--on': mySpicyLimit === i }"
          @tap="mySpicyLimit = i"
        >{{ label }}</view>
      </view>
    </view>

    <!-- 忌口 -->
    <view class="card">
      <view class="card__head">
        <text class="card__title">不吃的</text>
        <text class="card__hint">已选 {{ avoidIds.length }} 样</text>
      </view>
      <text class="tip">点一下选中，再点取消。带这些食材的菜不会出现在推荐里，但你自己动手点还是能点——忌口是提醒，不是牢笼。</text>

      <view v-for="g in groups" :key="g.key" class="group">
        <text class="group__name">{{ g.name }}</text>
        <view class="chips">
          <view
            v-for="ing in g.items"
            :key="ing.id"
            class="chip chip--sm"
            :class="{ 'chip--off': avoidIds.includes(ing.id) }"
            @tap="toggleAvoid(ing.id)"
          >{{ ing.name }}</view>
        </view>
      </view>
    </view>

    <!-- 默认份数 -->
    <view class="card">
      <view class="card__head">
        <text class="card__title">平时做几份</text>
        <text class="card__hint">点单时还能单独改</text>
      </view>
      <view class="stepper">
        <view class="stepper__btn" @tap="stepServings(-1)">−</view>
        <text class="stepper__num">{{ defaultServings }}</text>
        <view class="stepper__btn" @tap="stepServings(1)">＋</view>
        <text class="stepper__tip">1 份 = 1 人份，买菜按这个乘</text>
      </view>
    </view>

    <!-- 预算 -->
    <view class="card">
      <view class="card__head">
        <text class="card__title">花多少</text>
        <text class="card__hint">先记着，还没参与推荐</text>
      </view>
      <view class="chips">
        <view
          v-for="(label, i) in BUDGET"
          :key="i"
          class="chip"
          :class="{ 'chip--on': budgetLevel === i + 1 }"
          @tap="budgetLevel = i + 1"
        >{{ label }}</view>
      </view>
      <text class="tip">当前版本仅保存预算档位，暂不参与推荐计算。</text>
    </view>

    <view class="fd-btn taste__save" :class="{ 'is-busy': saving }" @tap="save">
      {{ saving ? '正在保存…' : '保存' }}
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { familyInfo, familyUpdate, getIngredientList } from '@/api'

const SPICY = ['不辣', '微辣', '中辣', '重辣']
const BUDGET = ['省着点', '正常', '想吃好点']
// 和后端 ShoppingService.CATEGORY_NAMES 一致，按超市动线排，不按数量排
const CATEGORY = [
  { key: 1, name: '蔬菜' },
  { key: 2, name: '肉禽蛋' },
  { key: 3, name: '水产' },
  { key: 4, name: '豆制品' },
  { key: 5, name: '调料' },
  { key: 6, name: '干货米面' }
]

const spicyLimit = ref(3)
const mySpicyLimit = ref(-1)
const defaultServings = ref(2)
const budgetLevel = ref(2)
const avoidIds = ref([])
const ingredients = ref([])
const saving = ref(false)

const groups = computed(() =>
  CATEGORY.map((c) => ({
    key: c.key,
    name: c.name,
    items: ingredients.value.filter((i) => i.category === c.key)
  })).filter((g) => g.items.length)
)

function spicyText(v) {
  return SPICY[v] || '不辣'
}

onLoad(async () => {
  try {
    const info = await familyInfo()
    spicyLimit.value = info.spicyLimit == null ? 3 : Number(info.spicyLimit)
    defaultServings.value = info.defaultServings || 2
    budgetLevel.value = info.budgetLevel || 2
    avoidIds.value = String(info.avoidIngredients || '')
      .split(',')
      .map((s) => Number(s))
      .filter((n) => n > 0)
    const me = (info.members || []).find((m) => m.me)
    // 后端个人辣度 null = 跟家里一样；0 是「不辣」，得当真
    mySpicyLimit.value = me && me.spicyLimit != null ? Number(me.spicyLimit) : -1
  } catch (e) {
    // 读不到就按默认值显示，保存时会再报一次
  }
  try {
    ingredients.value = (await getIngredientList()) || []
  } catch (e) {
    ingredients.value = []
  }
})

function toggleAvoid(id) {
  const i = avoidIds.value.indexOf(id)
  if (i >= 0) avoidIds.value.splice(i, 1)
  else avoidIds.value.push(id)
}

function stepServings(d) {
  const next = defaultServings.value + d
  if (next < 1 || next > 9) return
  defaultServings.value = next
}

async function save() {
  if (saving.value) return
  saving.value = true
  try {
    await familyUpdate({
      spicyLimit: spicyLimit.value,
      avoidIngredients: avoidIds.value.join(','),
      defaultServings: defaultServings.value,
      budgetLevel: budgetLevel.value,
      mySpicyLimit: mySpicyLimit.value
    })
    uni.showToast({ title: '记下了', icon: 'none' })
    setTimeout(() => uni.navigateBack(), 700)
  } catch (e) {
    // request 层已提示
  } finally {
    saving.value = false
  }
}
</script>

<style lang="scss" scoped>
.taste {
  padding-bottom: 200rpx;

  &__save {
    position: fixed;
    left: $fd-gap-lg;
    right: $fd-gap-lg;
    bottom: 40rpx;

    &.is-busy {
      opacity: 0.6;
    }
  }
}

.lead {
  display: block;
  font-size: 24rpx;
  line-height: 1.7;
  color: $fd-text-sub;
  margin-bottom: $fd-gap-lg;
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
    color: $fd-primary;
  }
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: $fd-gap-sm;
}

.chip {
  padding: 12rpx 26rpx;
  border-radius: $fd-radius-tag;
  background: #f6f3ef;
  font-size: 26rpx;
  color: $fd-text-sub;

  &--on {
    background: $fd-primary;
    color: #fff;
  }

  // 忌口选中用「划掉」的观感，比反色更直观：这玩意儿我们不吃
  &--off {
    background: rgba(0, 0, 0, 0.06);
    color: $fd-text-weak;
    text-decoration: line-through;
  }

  &--sm {
    padding: 10rpx 20rpx;
    font-size: 24rpx;
  }
}

.tip {
  display: block;
  font-size: 22rpx;
  line-height: 1.7;
  color: $fd-text-weak;
  margin-bottom: $fd-gap-md;
}

.group {
  margin-top: $fd-gap-md;

  &__name {
    display: block;
    font-size: 23rpx;
    color: $fd-text-sub;
    margin-bottom: $fd-gap-sm;
  }
}

.stepper {
  display: flex;
  align-items: center;
  gap: $fd-gap-md;

  &__btn {
    width: 64rpx;
    height: 64rpx;
    border-radius: 50%;
    background: #f6f3ef;
    color: $fd-text;
    font-size: 34rpx;
    display: flex;
    align-items: center;
    justify-content: center;
  }

  &__num {
    font-size: 40rpx;
    font-weight: 700;
    color: $fd-primary;
    min-width: 60rpx;
    text-align: center;
  }

  &__tip {
    font-size: 22rpx;
    color: $fd-text-weak;
  }
}
</style>
