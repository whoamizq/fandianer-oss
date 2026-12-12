<template>
  <view class="fd-page finish">
    <view class="finish__hero">
      <text class="finish__emoji">🍱</text>
      <text class="finish__dish">{{ dishName }}</text>
      <text class="finish__time">这次用了 {{ durationText }}</text>
    </view>

    <view class="finish__rate">
      <text class="finish__label">本餐评价</text>
      <view class="stars">
        <text
          v-for="n in 5"
          :key="n"
          class="stars__item"
          :class="{ 'stars__item--on': n <= rating }"
          @tap="rating = n"
        >★</text>
      </view>
    </view>

    <view class="finish__cost">
      <text class="finish__label">这顿花了多少</text>
      <view class="finish__costrow">
        <text class="finish__yuan">¥</text>
        <input
          v-model="cost"
          class="finish__costinput"
          type="digit"
          placeholder="不记也行"
          placeholder-class="finish__ph"
        />
      </view>
      <text class="finish__costhint">大概数就行，记久了能看出一个月买菜花多少</text>
    </view>

    <textarea
      v-model="note"
      class="finish__note"
      placeholder="留一句，比如：下次少放点盐"
      placeholder-class="finish__ph"
      :maxlength="100"
    />

    <view class="fd-btn finish__btn" @tap="save">收工打卡</view>
    <text class="finish__hint">打卡后会计入连续天数，日历上亮一个点</text>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { cookDetail, orderRate, orderCost } from '@/api'

const dishName = ref('')
const total = ref(0)
const rating = ref(5)
const note = ref('')
const cost = ref('')
const sessionId = ref(0)
const orderDishId = ref(0)
const orderId = ref(0)
const saving = ref(false)

const durationText = computed(() => {
  const m = Math.floor(total.value / 60)
  const s = total.value % 60
  if (!total.value) return '一小会儿'
  return m ? `${m} 分 ${s} 秒` : `${s} 秒`
})

onLoad(async (q) => {
  dishName.value = decodeURIComponent(q.dishName || '这一餐')
  total.value = Number(q.total || 0)
  sessionId.value = Number(q.sessionId || 0)
  orderDishId.value = Number(q.orderDishId || 0)
  orderId.value = Number(q.orderId || 0)

  // 从记录页直接进来时没有参数，回查一次会话把菜名和时长补齐
  if (sessionId.value && (!dishName.value || !total.value || !orderDishId.value || !orderId.value)) {
    try {
      const vo = await cookDetail(sessionId.value)
      dishName.value = vo.dishName || dishName.value
      total.value = vo.totalSeconds || vo.elapsedSeconds || total.value
      orderDishId.value = vo.orderDishId || orderDishId.value
      orderId.value = vo.orderId || orderId.value
    } catch (e) {
      // 查不到就按传进来的参数显示，不挡打卡
    }
  }
})

async function save() {
  if (saving.value) return
  if (!orderDishId.value) {
    uni.showToast({ title: '这餐还没关联订单', icon: 'none' })
    return
  }
  saving.value = true
  try {
    await orderRate({ orderDishId: orderDishId.value, rating: rating.value, note: note.value })
    // 金额独立提交，记账失败不影响打卡
    const money = Number(cost.value)
    if (orderId.value && money > 0) {
      try {
        await orderCost(orderId.value, money)
      } catch (e) {
        // 记账失败不提示，下次点单页还能补
      }
    }
    // #ifdef MP-WEIXIN
    uni.vibrateShort({ type: 'light' })
    // #endif
    uni.showToast({ title: '打卡了', icon: 'none' })
    setTimeout(() => uni.switchTab({ url: '/pages/record/index' }), 700)
  } catch (e) {
    // request 层已提示
  } finally {
    saving.value = false
  }
}
</script>

<style lang="scss" scoped>
.finish {
  &__hero {
    display: flex;
    flex-direction: column;
    align-items: center;
    padding: $fd-gap-xl 0;
  }

  &__emoji {
    font-size: 100rpx;
    margin-bottom: $fd-gap-md;
  }

  &__dish {
    font-size: 36rpx;
    font-weight: 600;
  }

  &__time {
    font-size: 26rpx;
    color: $fd-text-sub;
    margin-top: $fd-gap-xs;
  }

  &__rate {
    background: $fd-card;
    border-radius: $fd-radius-card;
    padding: $fd-gap-lg;
    box-shadow: $fd-shadow;
    display: flex;
    flex-direction: column;
    align-items: center;
  }

  &__label {
    font-size: 26rpx;
    color: $fd-text-sub;
    margin-bottom: $fd-gap-sm;
  }

  &__note {
    width: 100%;
    height: 160rpx;
    background: $fd-card;
    border-radius: $fd-radius-btn;
    padding: $fd-gap-md;
    margin-top: $fd-gap-lg;
    font-size: 28rpx;
  }

  &__cost {
    background: $fd-card;
    border-radius: $fd-radius-card;
    padding: $fd-gap-lg;
    box-shadow: $fd-shadow;
    margin-top: $fd-gap-lg;
  }

  &__costrow {
    display: flex;
    align-items: baseline;
    gap: $fd-gap-xs;
    margin-top: $fd-gap-sm;
  }

  &__yuan {
    font-size: 32rpx;
    color: $fd-primary;
  }

  &__costinput {
    flex: 1;
    font-size: 44rpx;
    font-weight: 600;
    color: $fd-text;
  }

  &__costhint {
    display: block;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-xs;
  }

  &__ph {
    color: $fd-text-weak;
  }

  &__btn {
    margin-top: $fd-gap-lg;
  }

  &__hint {
    display: block;
    text-align: center;
    font-size: 22rpx;
    color: $fd-text-weak;
    margin-top: $fd-gap-md;
  }
}

.stars {
  display: flex;
  gap: $fd-gap-md;

  &__item {
    font-size: 56rpx;
    color: #e5e5e5;

    &--on {
      color: $fd-primary;
    }
  }
}
</style>
