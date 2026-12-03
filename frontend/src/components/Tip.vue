<script setup>
/** 悬浮提示：ⓘ 图标 + 纯 CSS tooltip，支持多行文案，深浅色主题通用 */
defineProps({
  text: { type: String, default: '' },
  width: { type: Number, default: 260 },
  placement: { type: String, default: 'top' }
})
</script>

<template>
  <span class="tip" :class="'tip-' + placement" tabindex="0">
    <span class="tip-icon">i</span>
    <span class="tip-body" :style="{ width: width + 'px' }">{{ text }}</span>
  </span>
</template>

<style>
.tip { position: relative; display: inline-flex; align-items: center; margin-left: 4px; cursor: help; outline: none; }
.tip-icon {
  width: 14px; height: 14px; border-radius: 50%;
  display: inline-flex; align-items: center; justify-content: center;
  font-size: 10px; font-style: italic; font-weight: 700;
  color: var(--text-3); border: 1px solid var(--line-strong); background: var(--surface-3);
  flex: 0 0 14px;
}
.tip:hover .tip-icon, .tip:focus .tip-icon { color: var(--accent-text); border-color: var(--accent); }
.tip-body {
  position: absolute; z-index: 60; padding: 8px 10px;
  background: var(--surface); color: var(--text-2);
  border: 1px solid var(--line-strong); border-radius: 8px;
  box-shadow: var(--shadow-pop);
  font-size: 12px; line-height: 1.6; white-space: pre-line;
  display: none; opacity: 0; visibility: hidden;
}
.tip-top .tip-body { bottom: calc(100% + 8px); left: 50%; transform: translate(-50%, 4px); }
.tip-right .tip-body { left: calc(100% + 8px); top: 50%; transform: translate(-4px, -50%); }
.tip:hover .tip-body, .tip:focus .tip-body {
  display: block; opacity: 1; visibility: visible;
}
.tip-top:hover .tip-body, .tip-top:focus .tip-body { transform: translate(-50%, 0); }
.tip-right:hover .tip-body, .tip-right:focus .tip-body { transform: translate(0, -50%); }
</style>
