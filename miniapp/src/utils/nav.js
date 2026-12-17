// 微信冷启动时页面栈尚未就绪，延后执行并合并同一时段的跳转。
let pending

export function deferNav(mode, url) {
  clearTimeout(pending)
  pending = setTimeout(() => {
    const pages = getCurrentPages()
    if ('/' + pages[pages.length - 1]?.route === url) return
    uni[mode]({ url })
  }, 60)
}
