<template>
  <text class="fd-tag" :class="'fd-tag--' + type">{{ text }}</text>
</template>

<script setup>
defineProps({
  text: { type: String, default: '' },
  // good 带饭优 / fair 带饭良 / poor 带饭差 / plain 普通标签
  type: { type: String, default: 'plain' }
})
</script>

<style lang="scss" scoped>
.fd-tag {
  display: inline-block;
  padding: 4rpx 12rpx;
  margin-right: $fd-gap-xs;
  border-radius: $fd-radius-tag;
  font-size: 22rpx;
  line-height: 1.4;
  background: #f5f5f5;
  color: $fd-text-sub;

  &--good {
    background: $fd-good-bg;
    color: $fd-good-fg;
  }
  &--fair {
    background: $fd-fair-bg;
    color: $fd-fair-fg;
  }
  &--poor {
    background: $fd-poor-bg;
    color: $fd-poor-fg;
  }
  &--warn {
    background: #fdeceb;
    color: #c0392b;
  }
}
</style>
