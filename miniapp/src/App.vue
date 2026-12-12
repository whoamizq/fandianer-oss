<script>
export default {
  onLaunch() {
    // 启动时不做路由跳转，交给登录页判断，避免首页闪一下再被踢走
    const sys = uni.getSystemInfoSync()
    uni.setStorageSync('statusBarHeight', sys.statusBarHeight || 20)
  }
}
</script>

<style lang="scss">
/* 全局基础样式。设计令牌在 uni.scss，已被 uni-app 自动注入到每个组件 */
page {
  background-color: $fd-bg;
  color: $fd-text;
  font-size: 28rpx;
  line-height: 1.5;
  -webkit-font-smoothing: antialiased;
}

view,
text {
  box-sizing: border-box;
}

/* 通用卡片 */
.fd-card {
  background: $fd-card;
  border-radius: $fd-radius-card;
  box-shadow: $fd-shadow;
}

/* 通用主按钮 */
.fd-btn {
  height: 88rpx;
  line-height: 88rpx;
  border-radius: $fd-radius-btn;
  background: $fd-primary;
  color: #fff;
  font-size: 30rpx;
  text-align: center;
}
.fd-btn:active {
  background: $fd-primary-dark;
}
.fd-btn--ghost {
  background: transparent;
  color: $fd-text-sub;
  border: 2rpx solid $fd-line;
}
.fd-btn--ghost:active {
  background: $fd-line;
}

/* 页面容器 */
.fd-page {
  min-height: 100vh;
  padding: $fd-gap-lg;
}
</style>
