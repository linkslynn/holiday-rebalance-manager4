<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Icon from './Icon.vue'
import {
  closeAll, closeOthers, closeRight, closeTab, isHome,
  refreshTab, tabsState
} from '../store/tabs'

const router = useRouter()
const bar = ref(null)

/* ---------------- 右键菜单 ---------------- */
const menu = ref({ open: false, x: 0, y: 0, path: '', title: '' })
const menuEl = ref(null)
const items = computed(() => {
  const path = menu.value.path
  const idx = tabsState.list.findIndex(t => t.path === path)
  const onlyOne = tabsState.list.length <= 1
  const home = isHome(path)
  const isLast = idx === tabsState.list.length - 1
  return [
    { key: 'refresh', label: '刷新', icon: 'refresh', disabled: false },
    { key: 'close', label: '关闭', icon: 'close', disabled: onlyOne || home },
    { key: 'closeRight', label: '关闭右侧', icon: 'arrow', disabled: home || isLast || onlyOne },
    { key: 'closeOthers', label: '关闭其他', icon: 'Menu', disabled: home || onlyOne },
    { key: 'closeAll', label: '关闭所有', icon: 'trash', disabled: home || onlyOne }
  ]
})

function onContextMenu(e, tab) {
  e.preventDefault()
  menu.value = { open: true, x: e.clientX, y: e.clientY, path: tab.path, title: tab.title }
  // 等菜单渲染后按实际尺寸做边界翻转
  nextTick(() => {
    const el = menuEl.value
    if (!el) return
    const rect = el.getBoundingClientRect()
    let x = e.clientX
    let y = e.clientY
    if (x + rect.width > window.innerWidth - 8) x = Math.max(8, x - rect.width)
    if (y + rect.height > window.innerHeight - 8) y = Math.max(8, y - rect.height)
    menu.value = { ...menu.value, x, y }
  })
}

function closeMenu() { menu.value.open = false }

function run(key) {
  const path = menu.value.path
  closeMenu()
  switch (key) {
    case 'refresh':
      refreshTab(path)
      break
    case 'close': {
      const next = closeTab(path)
      if (next) router.push(next)
      break
    }
    case 'closeRight':
      closeRight(path)
      if (!tabsState.list.find(t => t.path === tabsState.active)) router.push(path)
      break
    case 'closeOthers': {
      const p = closeOthers(path)
      if (p) router.push(p)
      break
    }
    case 'closeAll':
      router.push(closeAll())
      break
  }
}

/* ---------------- 点击切换 ---------------- */
function activate(tab) {
  if (tabsState.active !== tab.path) router.push(tab.path)
}

/* ---------------- 横向滚动（tab 多时） ---------------- */
function onWheel(e) {
  if (!bar.value) return
  if (Math.abs(e.deltaY) > Math.abs(e.deltaX)) {
    bar.value.scrollLeft += e.deltaY
    e.preventDefault()
  }
}

function onDocClick() { if (menu.value.open) closeMenu() }
onMounted(() => {
  document.addEventListener('mousedown', onDocClick)
  window.addEventListener('resize', closeMenu)
})
onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDocClick)
  window.removeEventListener('resize', closeMenu)
})
</script>

<template>
  <div class="tabs-bar-wrap">
    <div ref="bar" class="tabs-bar" @wheel="onWheel">
      <button v-for="t in tabsState.list" :key="t.path"
              type="button" class="tab-item"
              :class="{ active: tabsState.active === t.path, home: isHome(t.path) }"
              @click="activate(t)"
              @contextmenu="onContextMenu($event, t)"
              @auxclick.middle.prevent="!isHome(t.path) && (() => { const n = closeTab(t.path); if (n) router.push(n) })()">
        <span class="tab-title" :title="t.title">{{ t.title }}</span>
        <span v-if="!isHome(t.path)" class="tab-close" title="关闭"
              @click.stop="() => { const n = closeTab(t.path); if (n) router.push(n) }">
          <Icon name="close" :size="11" />
        </span>
      </button>
    </div>

    <teleport to="body">
      <div v-if="menu.open" ref="menuEl" class="tab-menu"
           :style="{ left: menu.x + 'px', top: menu.y + 'px' }"
           @mousedown.stop>
        <button v-for="it in items" :key="it.key" type="button" class="tab-menu-item"
                :class="{ disabled: it.disabled }"
                :disabled="it.disabled"
                @click="!it.disabled && run(it.key)">
          <Icon :name="it.icon" :size="13" />
          <span>{{ it.label }}</span>
        </button>
      </div>
    </teleport>
  </div>
</template>

<style scoped>
/* ============ 标签栏：卡片式 + 明显激活态 ============ */
.tabs-bar-wrap {
  display: flex; align-items: center;
  height: 40px; flex: 0 0 40px;
  background: var(--bg-elev);
  border-bottom: 1px solid var(--line);
  padding: 0 12px;
  /* 注意：sticky 元素自身不能 overflow:hidden，否则吸顶会失效；横向滚动交给内层 */
  overflow: visible;
  position: sticky; top: 52px; z-index: var(--z-tabs);
  background: var(--bg-elev);
  backdrop-filter: blur(10px);
  box-shadow: 0 1px 0 var(--line), 0 6px 16px -12px rgba(0,0,0,.6);
}
.tabs-bar {
  display: flex; align-items: center; gap: 6px;
  overflow-x: auto; overflow-y: hidden;
  height: 100%; width: 100%;
  scrollbar-width: none;
  padding-top: 4px;
  scroll-behavior: smooth;
}
.tabs-bar::-webkit-scrollbar { display: none; }

.tab-item {
  /* 尺寸恒定：统一 30px 高，避免激活切换时抖动 */
  display: inline-flex; align-items: center; gap: 4px;
  height: 30px; padding: 0 8px 0 10px; min-width: 92px; max-width: 176px;
  border: 1px solid transparent; border-bottom: none;
  border-radius: 8px 8px 0 0;
  background: var(--surface-2);
  color: var(--text-3); font-size: 12.5px;
  cursor: pointer; white-space: nowrap; flex: 0 0 auto;
  position: relative;
  transition: background .14s var(--ease-out), color .14s var(--ease-out);
}
.tab-item:hover { background: var(--surface-3); color: var(--text-2); }

/* 激活：亮底 + 主题色文字 + 顶部高光 + 底部指示线 */
.tab-item.active {
  background: var(--surface);
  color: var(--accent-text);
  font-weight: 600;
  border-color: var(--line-strong);
  box-shadow: var(--shadow-card);
}
.tab-item.active::after {
  content: ''; position: absolute; left: 0; right: 0; bottom: 0;
  height: 2px; background: var(--accent); border-radius: 2px 2px 0 0;
}

/* 首页固定标签：与业务标签间加硬分割线 */
.tab-item.home { min-width: 78px; }
.tab-item.home::before,
.tab-item.home + .tab-item::before {
  content: ''; position: absolute; top: 6px; bottom: 6px; width: 1px;
  background: var(--line-strong);
}
.tab-item.home::before { right: -4px; }
.tab-item.home + .tab-item::before { left: -4px; }

.tab-title { overflow: hidden; text-overflow: ellipsis; }
.tab-close {
  display: inline-flex; align-items: center; justify-content: center;
  width: 15px; height: 15px; margin-left: 1px; border-radius: 3px;
  color: var(--text-3); flex: 0 0 auto;
  opacity: 0; transition: opacity .12s, background .12s, color .12s;
}
.tab-item:hover .tab-close { opacity: 1; }
/* 激活标签的关闭按钮常显且颜色更亮，与非激活态区分 */
.tab-item.active .tab-close { opacity: 1; color: var(--text-2); }
.tab-close:hover { background: var(--accent-dim); color: var(--accent-text); }

/* ============ 右键菜单 ============ */
.tab-menu {
  position: fixed; z-index: var(--z-float);
  min-width: 136px; padding: 4px;
  background: var(--surface); border: 1px solid var(--line-strong);
  border-radius: 8px; box-shadow: var(--shadow-pop);
}
.tab-menu-item {
  display: flex; align-items: center; gap: 8px;
  width: 100%; height: 30px; padding: 0 8px;
  border: none; border-radius: 5px; background: transparent;
  color: var(--text-2); font-size: 12.5px; cursor: pointer; text-align: left;
}
.tab-menu-item:hover:not(.disabled) { background: var(--surface-3); color: var(--text); }
.tab-menu-item.disabled { opacity: .35; cursor: not-allowed; }
</style>
