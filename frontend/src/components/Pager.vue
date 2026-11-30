<script setup>
import { computed } from 'vue'

const props = defineProps({
  total: { type: Number, default: 0 },
  page: { type: Number, default: 1 },
  size: { type: Number, default: 20 }
})
const emit = defineEmits(['update:page', 'update:size'])

const pages = computed(() => Math.max(1, Math.ceil(props.total / props.size)))
const list = computed(() => {
  const out = []
  const cur = props.page
  const max = pages.value
  if (max <= 7) { for (let i = 1; i <= max; i++) out.push(i); return out }
  out.push(1)
  if (cur > 3) out.push('...')
  for (let i = Math.max(2, cur - 1); i <= Math.min(max - 1, cur + 1); i++) out.push(i)
  if (cur < max - 2) out.push('...')
  out.push(max)
  return out
})

function go(p) {
  if (p === '...' || p < 1 || p > pages.value || p === props.page) return
  emit('update:page', p)
}
</script>

<template>
  <div class="table-foot">
    <div class="pager-size">
      <span>共 <b class="tabnum">{{ total }}</b> 条</span>
      <select class="select" style="width:96px;height:28px"
              :value="size" @change="emit('update:size', Number($event.target.value))">
        <option v-for="s in [20, 50, 100]" :key="s" :value="s">{{ s }} 条/页</option>
      </select>
    </div>
    <div class="pager">
      <span class="pg-btn" :class="{ disabled: page <= 1 }" @click="go(page - 1)">上一页</span>
      <span v-for="p in list" :key="p" class="pg-btn" :class="{ active: p === page, dots: p === '...' }"
            @click="go(p)">{{ p }}</span>
      <span class="pg-btn" :class="{ disabled: page >= pages }" @click="go(page + 1)">下一页</span>
    </div>
  </div>
</template>

<style>
.pager .pg-btn.dots { cursor: default; opacity: .6; }
</style>
