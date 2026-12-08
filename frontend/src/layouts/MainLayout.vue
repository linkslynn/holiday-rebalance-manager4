<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import TabsBar from '../components/TabsBar.vue'
import { state, roleLabel, toggleTheme, logout, can, isManager } from '../store'
import { openTab, restoreTabs, resetTabs, tabsState, versionOf } from '../store/tabs'
import { api } from '../api'

const route = useRoute()
const router = useRouter()
const open = ref(false)
const userMenu = ref(false)

const MENU = [
  { label: '概览', items: [{ key: 'dashboard', label: '首页', icon: 'Home', roles: ['EMPLOYEE', 'CLERK', 'ADMIN'] }] },
  {
    label: '我的', items: [
      { key: 'my-balance', label: '台账记录', icon: 'TrendCharts', roles: ['EMPLOYEE'] },
      { key: 'my-overtime', label: '我的加班', icon: 'Clock', roles: ['EMPLOYEE'] },
      { key: 'my-leave', label: '我的调休', icon: 'Calendar', roles: ['EMPLOYEE'] }
    ]
  },
  {
    label: '审批管理', items: [
      { key: 'approval', label: '审批中心', icon: 'Role', roles: ['CLERK', 'ADMIN'] }
    ]
  },
  {
    label: '台账管理', items: [
      { key: 'ledger-overtime', label: '加班台账', icon: 'Document', roles: ['CLERK', 'ADMIN'] },
      { key: 'ledger-leave', label: '调休台账', icon: 'Calendar', roles: ['CLERK', 'ADMIN'] }
    ]
  },
  {
    label: '报表中心', items: [
      { key: 'all-staff', label: '调休总览', icon: 'PieChart', roles: ['CLERK', 'ADMIN'] },
      { key: 'stats', label: '统计分析', icon: 'TrendCharts', roles: ['CLERK', 'ADMIN'] }
    ]
  },
  {
    label: '系统设置', items: [
      { key: 'holiday', label: '节假日日历', icon: 'Date', roles: ['CLERK', 'ADMIN'] },
      { key: 'users', label: '用户管理', icon: 'UserGroup', roles: ['ADMIN'] },
      { key: 'config', label: '角色与权限', icon: 'Config', roles: ['ADMIN'] },
      { key: 'settings', label: '规则参数', icon: 'Clock', roles: ['ADMIN'] },
      { key: 'audit', label: '审计日志', icon: 'Document', roles: ['CLERK', 'ADMIN'] },
      { key: 'syslog', label: '系统日志', icon: 'Menu', roles: ['ADMIN'] }
    ]
  },
  {
    label: '消息', items: [
      { key: 'messages', label: '消息', icon: 'Mail', roles: ['EMPLOYEE', 'CLERK', 'ADMIN'] },
      { key: 'my-applications', label: '我的申请', icon: 'Document', roles: ['EMPLOYEE'] }
    ]
  }
]

const menu = computed(() => MENU
  .map(g => ({ ...g, items: g.items.filter(it => it.roles.some(r => state.roles.includes(r))) }))
  .filter(g => g.items.length))

async function loadBalance() {
  if (isManager.value) return
  try {
    const d = await api.get('/balance/me')
    balance.value = Math.round(Number(d.balance || 0) * 100) / 100
    state.meta.myBalance = balance.value
  } catch (e) { balance.value = null }
}
onMounted(loadBalance)
watch(() => route.path, () => { if (!isManager.value) loadBalance() })

const title = computed(() => route.meta.title || '首页')
const themeTip = computed(() => {
  const mode = state.themeMode === 'auto' ? '自动（6:00-18:00 浅色）' : '手动'
  const cur = state.theme === 'dark' ? '深色' : '浅色'
  return `当前：${cur} · ${mode}（点击依次切换 自动 → 浅色 → 深色）`
})
const group = computed(() => route.meta.group || '概览')
const pending = computed(() => state.meta.pending || {})
const balance = ref(null)

watch(() => route.path, () => { open.value = false })

function go(key) {
  router.push('/' + key)
}

// 先恢复上次会话的标签（F5 后不丢失），再与当前路由对齐
restoreTabs()

// 路由 → 标签联动：进入页面即登记标签并设为激活
watch(() => route.path, (path) => {
  if (!path || path === '/login' || path === '/change-password') return
  const t = route.meta?.title || path
  openTab(path, t)
}, { immediate: true })

// F5 恢复标签列表后再对齐一次激活项
onMounted(() => {
  const path = route.path
  if (path && path !== '/login' && path !== '/change-password') {
    openTab(path, route.meta?.title || path)
  }
})

const userBtn = ref(null)
const userMenuPos = ref({ right: 0, top: 0 })
const userMenuStyle = computed(() => ({
  position: 'fixed',
  right: userMenuPos.value.right + 'px',
  top: userMenuPos.value.top + 'px',
  zIndex: 'var(--z-float)'
}))

function toggleUserMenu() {
  if (userMenu.value) { userMenu.value = false; return }
  const btn = userBtn.value
  if (!btn) return
  const r = btn.getBoundingClientRect()
  // 菜单右边缘与按钮右边缘对齐，紧贴按钮下方 8px
  userMenuPos.value = { right: Math.max(8, window.innerWidth - r.right), top: r.bottom + 8 }
  userMenu.value = true
}

function menuGo(key, logout) {
  userMenu.value = false
  if (logout) { doLogout(); return }
  if (key) go(key)
}
function onDocDown(e) {
  if (!userMenu.value) return
  if (e.target.closest && (e.target.closest('.user-menu-wrap') || e.target.closest('.user-menu'))) return
  userMenu.value = false
}
function closeMenuOnScroll() { userMenu.value = false }
onMounted(() => {
  document.addEventListener('mousedown', onDocDown)
  window.addEventListener('resize', closeMenuOnScroll)
  window.addEventListener('scroll', closeMenuOnScroll, true)
})
onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDocDown)
  window.removeEventListener('resize', closeMenuOnScroll)
  window.removeEventListener('scroll', closeMenuOnScroll, true)
})

async function doLogout() {
  resetTabs()
  await logout()
}
</script>

<template>
  <div class="layout">
    <div class="nav-mask" :class="{ show: open }" @click="open = false"></div>
    <aside class="sidebar" :class="{ open }">
      <div class="logo">
        <span class="logo-mark">调</span>
        <span class="logo-text"><b>调休管家</b><span>v4.00 · 内网</span></span>
      </div>
      <nav class="menu">
        <template v-for="g in menu" :key="g.label">
          <div class="menu-group-title">{{ g.label }}</div>
          <div v-for="it in g.items" :key="it.key" class="menu-item" :class="{ active: route.path === '/' + it.key }"
               role="link" tabindex="0" @click="go(it.key)" @keydown.enter="go(it.key)">
            <Icon :name="it.icon" />
            <span>{{ it.label }}</span>
            <span v-if="it.key === 'approval' && pending.total" class="menu-badge">{{ pending.total }}</span>
          </div>
        </template>

      </nav>
      <div class="sidebar-foot">
        单实例部署 · 东八区<br>2.0 数据已全量迁移（只读备份）
      </div>
    </aside>

    <div class="main">
      <header class="header">
        <div style="display:flex;align-items:center;gap:10px;min-width:0">
          <button class="nav-toggle" title="展开菜单" @click="open = !open">
            <Icon name="Menu" :size="18" />
          </button>
          <div class="brand-title">调休管家 <span>4.0</span></div>
        </div>
        <div class="header-right">
          <span v-if="!isManager && balance !== null" class="balance-pill" title="可用调休余额">
            可用 {{ balance }} h
          </span>
          <span v-if="isManager" class="tag tag-neutral" style="height:26px">{{ roleLabel }}</span>
          <button class="icon-btn" title="消息" @click="go('messages')">
            <Icon name="Mail" />
            <span v-if="(state.meta.pending && state.meta.pending.unread) || false" class="dot-num">{{ state.meta.pending.unread }}</span>
          </button>
          <button class="icon-btn" :title="themeTip" @click="toggleTheme">
            <Icon :name="state.theme === 'dark' ? 'sun' : 'moon'" />
            <span v-if="state.themeMode === 'auto'" class="theme-auto-dot" title="跟随时间自动切换"></span>
          </button>
          <div class="user-menu-wrap">
            <button ref="userBtn" class="user-chip" role="link" tabindex="0" type="button" @click="toggleUserMenu">
              <span class="avatar">{{ (state.user?.name || '?').slice(0, 1) }}</span>
              <span class="name">{{ state.user?.name }}</span>
              <Icon name="arrow" :size="13" />
            </button>
            <teleport to="body">
              <div v-if="userMenu" class="user-menu" :style="userMenuStyle" @mousedown.stop>
                <button type="button" class="user-menu-item" @click="menuGo('config')">系统授权</button>
                <button type="button" class="user-menu-item" @click="menuGo('profile')">个人中心</button>
                <div class="user-menu-sep"></div>
                <button type="button" class="user-menu-item danger" @click="menuGo(null, true)">退出登录</button>
              </div>
            </teleport>
          </div>
        </div>
      </header>

      <TabsBar />

      <main class="content">
        <router-view v-slot="{ Component, route }">
          <keep-alive :max="12">
            <component :is="Component" :key="route.path + '#' + versionOf(route.path)" />
          </keep-alive>
        </router-view>
      </main>
    </div>
  </div>
</template>

<style>
.icon-btn { position: relative; }
.balance-pill {
  display: inline-flex; align-items: center; height: 26px; padding: 0 10px;
  border-radius: var(--r-full); background: var(--accent-dim); color: var(--accent-text);
  font-size: var(--fs-xs); font-weight: 600; white-space: nowrap;
}
.theme-auto-dot {
  position: absolute; right: 5px; bottom: 5px;
  width: 5px; height: 5px; border-radius: 50%;
  background: var(--accent);
  pointer-events: none;
}

.user-menu-wrap { position: relative; }
.user-menu {
  min-width: 148px; padding: 5px;
  background: var(--bg-elev);
  border: 1px solid var(--line-strong);
  border-radius: 9px;
  box-shadow: 0 12px 32px rgba(0, 0, 0, .55), 0 2px 8px rgba(0, 0, 0, .35);
  backdrop-filter: blur(10px);
}
.user-menu-item {
  display: block; width: 100%; height: 34px; padding: 0 12px;
  border: none; border-radius: 6px; background: transparent;
  color: var(--text-2); font-size: 13px; cursor: pointer;
  text-align: left; line-height: 34px;
  transition: background .12s, color .12s;
}
.user-menu-item:hover { background: var(--surface-3); color: var(--text); }
.user-menu-item.danger { color: var(--text-2); }
.user-menu-item.danger:hover { background: var(--danger-dim); color: var(--danger); }
.user-menu-sep { height: 1px; margin: 5px 8px; background: var(--line); }
</style>
