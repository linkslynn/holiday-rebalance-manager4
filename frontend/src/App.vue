<script setup>
import { state } from './store'
</script>

<template>
  <router-view v-slot="{ Component }">
    <component :is="Component" />
  </router-view>

  <!-- Toast 挂载点：与原型一致的右下角浮层 -->
  <div id="toast-host" class="toast-host">
    <transition-group name="toast">
      <div v-for="t in state.toasts" :key="t.id" class="toast" :class="'toast-' + t.type">
        <span class="toast-dot"></span>{{ t.msg }}
      </div>
    </transition-group>
  </div>
</template>

<style>
.toast-host {
  position: fixed;
  right: 20px;
  bottom: 24px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  z-index: 9999;
  pointer-events: none;
}
.toast {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 220px;
  max-width: min(420px, 90vw);
  padding: 12px 16px;
  border-radius: var(--r-3);
  background: var(--surface);
  border: 1px solid var(--line-strong);
  box-shadow: var(--shadow-pop);
  font-size: var(--fs-sm);
  color: var(--text);
}
.toast-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--accent); flex: 0 0 8px; }
.toast-warn .toast-dot { background: var(--warn); }
.toast-danger .toast-dot { background: var(--danger); }
.toast-enter-active, .toast-leave-active { transition: all .22s var(--ease-out); }
.toast-enter-from, .toast-leave-to { opacity: 0; transform: translateY(8px); }
</style>
