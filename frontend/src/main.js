import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import './styles/proto.css'
import './styles/responsive.css'
import './styles/themes-extra.css'
import { boot } from './store'

// 整页刷新/重新打开时清理录入草稿（草稿只用于页面内误关弹窗的兜底）
try {
  ['tx4.draft.overtime', 'tx4.draft.leave', 'tx4.draft.appeal.ot', 'tx4.draft.appeal.lv', 'tx4.draft.announce']
    .forEach(k => sessionStorage.removeItem(k))
} catch (e) {}

boot().finally(() => {
  const app = createApp(App)

  // 全局兜底：任一组件渲染异常时，先把错误落控制台并给用户一个可见出口，
  // 避免出现"整页空白、数据不见、用户不知道发生了什么"的情况。
  app.config.errorHandler = (err, instance, info) => {
    console.error('[app error]', info, err)
    showFatalBanner(info, err)
  }
  router.onError((err) => {
    console.error('[router error]', err)
    showFatalBanner('路由加载失败', err)
  })

  app.use(router).mount('#app')
})

/** 不依赖 Vue 的兜底提示条：即使组件树已崩也能显示 */
let bannerShown = false
function showFatalBanner(info, err) {
  if (bannerShown) return
  bannerShown = true
  const el = document.createElement('div')
  el.style.cssText = [
    'position:fixed', 'left:50%', 'top:16px', 'transform:translateX(-50%)', 'z-index:2147483647',
    'max-width:min(720px,92vw)', 'padding:12px 16px', 'border-radius:10px',
    'background:#FFF4E5', 'border:1px solid #F0B37E', 'color:#7A4A12',
    'font:13px/1.6 system-ui,sans-serif', 'box-shadow:0 8px 24px rgba(0,0,0,.18)',
    'display:flex', 'gap:12px', 'align-items:flex-start'
  ].join(';')
  el.innerHTML = '<div style="flex:1"><b>页面渲染出现异常</b><br>' +
    '已记录错误信息，可先刷新页面继续使用；若反复出现请把控制台信息反馈给管理员。' +
    '<div style="margin-top:2px;opacity:.7">' + String(info || '') + '</div></div>'
  const btn = document.createElement('button')
  btn.textContent = '刷新'
  btn.style.cssText = 'border:1px solid #F0B37E;background:#fff;color:#7A4A12;border-radius:6px;padding:4px 10px;cursor:pointer;flex:0 0 auto'
  btn.onclick = () => location.reload()
  el.appendChild(btn)
  document.body.appendChild(el)
  console.error('[fatal banner]', err)
}
