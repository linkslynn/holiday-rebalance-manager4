import { createRouter, createWebHashHistory } from 'vue-router'
import { state } from '../store'
import MainLayout from '../layouts/MainLayout.vue'

const pages = [
  { path: 'dashboard', component: () => import('../views/Dashboard.vue'), meta: { title: '首页', group: '概览' } },
  { path: 'my-balance', component: () => import('../views/MyBalance.vue'), meta: { title: '台账记录', group: '我的', roles: ['EMPLOYEE'] } },
  { path: 'my-overtime', component: () => import('../views/MyOvertime.vue'), meta: { title: '我的加班', group: '我的', roles: ['EMPLOYEE'] } },
  { path: 'my-leave', component: () => import('../views/MyLeave.vue'), meta: { title: '我的调休', group: '我的', roles: ['EMPLOYEE'] } },
  { path: 'appeal-overtime', component: () => import('../views/AppealOvertime.vue'), meta: { title: '申请补录 · 加班', group: '我的', roles: ['EMPLOYEE'] } },
  { path: 'appeal-leave', component: () => import('../views/AppealLeave.vue'), meta: { title: '申请补录 · 调休', group: '我的', roles: ['EMPLOYEE'] } },
  { path: 'profile', component: () => import('../views/Profile.vue'), meta: { title: '个人中心', group: '我的' } },
  { path: 'messages', component: () => import('../views/Messages.vue'), meta: { title: '消息', group: '消息' } },
  { path: 'my-applications', component: () => import('../views/MyApplications.vue'), meta: { title: '我的申请', group: '消息', roles: ['EMPLOYEE'] } },
  { path: 'approval', component: () => import('../views/Approval.vue'), meta: { title: '审批中心', group: '审批管理', roles: ['CLERK', 'ADMIN'] } },
  { path: 'ledger-overtime', component: () => import('../views/LedgerOvertime.vue'), meta: { title: '加班台账', group: '台账管理', roles: ['CLERK', 'ADMIN'] } },
  { path: 'ledger-leave', component: () => import('../views/LedgerLeave.vue'), meta: { title: '调休台账', group: '台账管理', roles: ['CLERK', 'ADMIN'] } },
  { path: 'all-staff', component: () => import('../views/AllStaff.vue'), meta: { title: '调休总览', group: '报表中心', roles: ['CLERK', 'ADMIN'] } },
  { path: 'stats', component: () => import('../views/Stats.vue'), meta: { title: '统计分析', group: '报表中心', roles: ['CLERK', 'ADMIN'] } },
  { path: 'holiday', component: () => import('../views/Holiday.vue'), meta: { title: '节假日日历', group: '系统设置', roles: ['CLERK', 'ADMIN'] } },
  { path: 'users', component: () => import('../views/Users.vue'), meta: { title: '用户管理', group: '系统设置', roles: ['ADMIN'] } },
  { path: 'config', component: () => import('../views/Config.vue'), meta: { title: '角色与权限', group: '系统设置', roles: ['ADMIN'] } },
  { path: 'settings', component: () => import('../views/Settings.vue'), meta: { title: '规则参数', group: '系统设置', roles: ['ADMIN'] } },
  { path: 'audit', component: () => import('../views/Audit.vue'), meta: { title: '审计日志', group: '系统设置', roles: ['CLERK', 'ADMIN'] } },
  { path: 'syslog', component: () => import('../views/SysLog.vue'), meta: { title: '系统日志', group: '系统设置', roles: ['ADMIN'] } },
  { path: 'forbidden', component: () => import('../views/Forbidden.vue'), meta: { title: '无访问权限', group: '概览' } }
]

const routes = [
  { path: '/login', component: () => import('../views/Login.vue'), meta: { public: true, bare: true, title: '登录' } },
  { path: '/change-password', component: () => import('../views/ChangePassword.vue'), meta: { bare: true, title: '修改密码' } },
  { path: '/', component: MainLayout, children: [...pages, { path: '', redirect: '/dashboard' }] },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({ history: createWebHashHistory(), routes })

router.beforeEach((to) => {
  const logged = !!state.user
  if (to.meta.public) return true
  if (!logged) return { path: '/login' }
  if (to.meta.roles && !to.meta.roles.some(r => state.roles.includes(r))) return { path: '/forbidden' }
  return true
})

export default router
