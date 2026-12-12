<template>
  <view class="fd-page confirm">
    <view class="confirm__dish">
      <text class="confirm__name">{{ titleText }}</text>
      <text class="confirm__meta">{{ minutes ? minutes + ' 分钟能出锅' : '预计 30 分钟' }}</text>
    </view>

    <view class="confirm__block">
      <text class="confirm__label">哪一餐</text>
      <view class="confirm__options">
        <view
          v-for="opt in mealOptions"
          :key="opt.value"
          class="chip"
          :class="{ 'chip--active': mealType === opt.value }"
          @tap="mealType = opt.value"
        >
          {{ opt.label }}
        </view>
      </view>
    </view>

    <view class="confirm__block">
      <text class="confirm__label">用餐日期</text>
      <picker mode="date" :value="orderDate" :start="today" @change="onDateChange">
        <view class="confirm__picker">{{ orderDate }} ›</view>
      </picker>
    </view>

    <view class="confirm__block">
      <text class="confirm__label">做几份<text v-if="servings > 2" class="confirm__hint">　买菜会按 {{ servings }} 人份算</text></text>
      <view class="confirm__options">
        <view
          v-for="n in servingOptions"
          :key="n"
          class="chip"
          :class="{ 'chip--active': servings === n }"
          @tap="servings = n"
        >
          {{ n }} 份
        </view>
      </view>
    </view>

    <view class="confirm__block">
      <text class="confirm__label">订单备注（选填）</text>
      <textarea
        v-model="note"
        class="confirm__textarea"
        placeholder="比如：明天想清淡点"
        placeholder-class="confirm__ph"
        :maxlength="200"
      />
    </view>

    <view class="fd-btn confirm__submit" @tap="submit">就这么定</view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { randomAccept, orderCreate } from '@/api'

const dishId = ref(0)
const dishIds = ref([])
const dishName = ref('')
const minutes = ref(0)
const note = ref('')
const mealType = ref(1)
const orderDate = ref('')
const today = ref('')
const pickId = ref(0)
const source = ref(1) // 1 手动选 2 随机 3 老规矩
const submitting = ref(false)
// 份数：1 份 = 1 人份。采购量按本单份数折算
const servings = ref(2)
const servingOptions = [2, 3, 4, 6, 8]

const mealOptions = [
  { label: '早餐', value: 3 },
  { label: '午餐', value: 1 },
  { label: '晚餐', value: 2 },
  { label: '夜宵', value: 4 }
]

// 单道直接显示名字，多道显示「番茄炒蛋 等 3 道」，别把长串菜名塞进标题
const titleText = computed(() => {
  if (dishIds.value.length > 1) return `${dishName.value.split(',')[0]} 等 ${dishIds.value.length} 道`
  return dishName.value || '这道菜'
})

onLoad((q) => {
  dishId.value = Number(q.dishId || 0)
  // 从菜谱库多选进来的，dishIds 是逗号分隔的一串
  dishIds.value = String(q.dishIds || '')
    .split(',')
    .map((s) => Number(s))
    .filter((n) => n > 0)
  if (!dishIds.value.length && dishId.value) dishIds.value = [dishId.value]
  dishName.value = decodeURIComponent(q.dishName || '')
  minutes.value = Number(q.minutes || 0)
  pickId.value = Number(q.pickId || 0)
  if (pickId.value) source.value = 2
  if (q.source) source.value = Number(q.source)

  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  today.value = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
  // 默认点明天中午，符合「带饭」的真实节奏
  const t = new Date(d.getTime() + 86400000)
  orderDate.value = `${t.getFullYear()}-${pad(t.getMonth() + 1)}-${pad(t.getDate())}`
})

function onDateChange(e) {
  orderDate.value = e.detail.value
}

async function submit() {
  if (submitting.value) return
  submitting.value = true
  try {
    if (pickId.value) {
      // 随机那张牌走 accept：后端把 pick 记成订单，顺带算一次采纳率
      await randomAccept({
        pickId: pickId.value,
        orderDate: orderDate.value,
        mealType: mealType.value,
        servings: servings.value,
        note: note.value
      })
    } else {
      await orderCreate({
        orderDate: orderDate.value,
        mealType: mealType.value,
        dishIds: dishIds.value,
        source: source.value,
        servings: servings.value,
        note: note.value
      })
    }
    // #ifdef MP-WEIXIN
    uni.vibrateShort({ type: 'light' })
    // #endif
    uni.showToast({ title: '记下了', icon: 'none' })
    setTimeout(() => uni.switchTab({ url: '/pages/home/index' }), 600)
  } catch (e) {
    // request 层已经弹过提示，这里不重复打扰
  } finally {
    submitting.value = false
  }
}
</script>

<style lang="scss" scoped>
.confirm {
  &__dish {
    background: $fd-card;
    border-radius: $fd-radius-card;
    box-shadow: $fd-shadow;
    padding: $fd-gap-lg;
    margin-bottom: $fd-gap-lg;
  }

  &__name {
    display: block;
    font-size: 40rpx;
    font-weight: 600;
  }

  &__meta {
    display: block;
    font-size: 24rpx;
    color: $fd-text-sub;
    margin-top: $fd-gap-xs;
  }

  &__block {
    margin-bottom: $fd-gap-lg;
  }

  &__label {
    display: block;
    font-size: 24rpx;
    color: $fd-text-sub;
    margin-bottom: $fd-gap-sm;
  }

  &__options {
    display: flex;
    gap: $fd-gap-sm;
    flex-wrap: wrap;
  }

  &__hint {
    color: $fd-primary;
  }

  &__picker {
    background: $fd-card;
    border-radius: $fd-radius-btn;
    padding: $fd-gap-md;
    font-size: 28rpx;
  }

  &__textarea {
    width: 100%;
    height: 180rpx;
    background: $fd-card;
    border-radius: $fd-radius-btn;
    padding: $fd-gap-md;
    font-size: 28rpx;
  }

  &__ph {
    color: $fd-text-weak;
  }

  &__submit {
    margin-top: $fd-gap-xl;
  }
}

.chip {
  padding: 12rpx 28rpx;
  border-radius: $fd-radius-tag;
  background: $fd-card;
  font-size: 26rpx;
  color: $fd-text-sub;

  &--active {
    background: $fd-primary;
    color: #fff;
  }
}
</style>
