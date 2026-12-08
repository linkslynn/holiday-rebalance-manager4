<script setup>
import { onBeforeUnmount, onMounted } from 'vue'
import Icon from './Icon.vue'

const props = defineProps({
  title: String,
  desc: String,
  width: { type: String, default: '' },   // '' | wide | xwide | xxwide
  okText: { type: String, default: '确定' },
  okLoading: Boolean,
  hideFoot: Boolean,
  noScroll: Boolean
})
const emit = defineEmits(['close', 'ok'])

function onKey(e) { if (e.key === 'Escape') emit('close') }
onMounted(() => {
  document.addEventListener('keydown', onKey)
  document.body.style.overflow = 'hidden'
})
onBeforeUnmount(() => {
  document.removeEventListener('keydown', onKey)
  document.body.style.overflow = ''
})
</script>

<template>
  <teleport to="body">
    <div class="mask" @click.self="emit('close')">
      <div class="dialog" :class="width">
        <div class="dialog-head">
          <div class="dialog-title">{{ title }}</div>
          <button class="icon-btn" title="关闭" @click="emit('close')"><Icon name="close" :size="16" /></button>
        </div>
        <div class="dialog-body" :class="{ 'no-scroll': noScroll }">
          <div v-if="desc" class="dialog-desc">{{ desc }}</div>
          <slot />
        </div>
        <div v-if="!hideFoot" class="dialog-foot">
          <slot name="footer">
            <button class="btn" @click="emit('close')">取消</button>
            <button class="btn btn-primary" :disabled="okLoading" @click="emit('ok')">
              {{ okLoading ? '处理中…' : okText }}
            </button>
          </slot>
        </div>
      </div>
    </div>
  </teleport>
</template>
