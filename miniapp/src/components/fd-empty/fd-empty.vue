<template>
  <view class="fd-empty">
    <text class="fd-empty__icon">{{ icon }}</text>
    <text class="fd-empty__text">{{ text }}</text>
    <view v-if="btnText" class="fd-btn fd-empty__btn" @tap="$emit('action')">{{ btnText }}</view>
  </view>
</template>

<script setup>
defineProps({
  icon: { type: String, default: '🍚' },
  text: { type: String, default: '这里还空着' },
  btnText: { type: String, default: '' }
})
defineEmits(['action'])
</script>

<style lang="scss" scoped>
.fd-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 120rpx $fd-gap-lg;

  &__icon {
    font-size: 88rpx;
    margin-bottom: $fd-gap-md;
  }

  &__text {
    font-size: 28rpx;
    color: $fd-text-sub;
    text-align: center;
    margin-bottom: $fd-gap-lg;
  }

  &__btn {
    width: 360rpx;
  }
}
</style>
