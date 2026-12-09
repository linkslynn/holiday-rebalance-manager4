<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { pinyin } from 'pinyin-pro'
import Icon from './Icon.vue'
import { state } from '../store'

/**
 * 员工选择器（可搜索下拉，Searchable Select）
 * - 输入框本身就是搜索框：点开即可键入汉字 / 全拼 / 首字母 / 账号 / 部门过滤
 * - 右侧箭头展开全量列表，弹层宽度与输入框严格等宽
 * - 列表只显示「姓名 + 拼音账号」，选中后岗位显示在输入框下方
 * - 上下键移动、回车选择；输入法组合中的回车不会误选
 */
const props = defineProps({
  modelValue: { type: [String, Number], default: '' },
  placeholder: { type: String, default: '请选择员工' },
  disabled: Boolean
})
const emit = defineEmits(['update:modelValue', 'change'])

const open = ref(false)
const kw = ref('')
const active = ref(0)
const composing = ref(false)
const root = ref(null)
const pop = ref(null)
const input = ref(null)
const popStyle = ref({})

const staff = computed(() => state.meta?.staff || [])

/** 预生成拼音全拼与首字母，避免每次输入都重新转换 */
const indexed = computed(() => staff.value.map(s => {
  const name = String(s.name || '')
  let full = '', ini = ''
  try {
    full = pinyin(name, { toneType: 'none', type: 'array' }).join('').toLowerCase()
    ini = pinyin(name, { pattern: 'first', toneType: 'none', type: 'array' }).join('').toLowerCase()
  } catch (e) { /* 生僻字转换失败时退回姓名匹配 */ }
  return { ...s, pyFull: full, pyIni: ini }
}))

const selected = computed(() => indexed.value.find(s => String(s.id) === String(props.modelValue)))

const filtered = computed(() => {
  const q = kw.value.trim().toLowerCase().replace(/\s+/g, '')
  if (!q) return indexed.value
  return indexed.value.filter(s => {
    const name = String(s.name || '').toLowerCase()
    return name.includes(q)
      || s.pyFull.includes(q)
      || s.pyIni.includes(q)
      || String(s.username || '').toLowerCase().includes(q)
      || String(s.department || '').toLowerCase().includes(q)
      || String(s.position || '').toLowerCase().includes(q)
  })
})

const text = computed(() => {
  if (open.value) return kw.value
  return selected.value ? selected.value.name : ''
})

function place() {
  const anchor = root.value
  if (!anchor) return
  const r = anchor.getBoundingClientRect()
  const h = (pop.value && pop.value.offsetHeight) || 280
  const gap = 6
  let left = r.left
  if (left + r.width > window.innerWidth - 8) left = Math.max(8, window.innerWidth - r.width - 8)
  let top = r.bottom + gap
  if (top + h > window.innerHeight - 8) {
    const up = r.top - h - gap
    top = up >= 8 ? up : Math.max(8, window.innerHeight - h - 8)
  }
  popStyle.value = { left: left + 'px', top: top + 'px', width: r.width + 'px' }
}

function show() {
  if (props.disabled || open.value) return
  open.value = true
  kw.value = ''
  active.value = 0
  nextTick(() => {
    place()
    requestAnimationFrame(place)
    input.value?.focus()
  })
}
function close() {
  if (!open.value) return
  open.value = false
  kw.value = ''
}
function toggleFromArrow() {
  if (props.disabled) return
  if (open.value) close()
  else { show(); input.value?.focus() }
}

function onInput(e) {
  kw.value = e.target.value
  active.value = 0
  if (!open.value) show()
}

function choose(s) {
  emit('update:modelValue', s.id)
  emit('change', s.id)
  close()
}

function onCompositionEnd(e) {
  composing.value = false
  onInput(e)
}

function onKey(e) {
  if (!open.value) {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Enter') show()
    return
  }
  if (composing.value || e.isComposing) return
  const n = filtered.value.length
  if (e.key === 'ArrowDown') { active.value = n ? (active.value + 1) % n : 0; e.preventDefault() }
  else if (e.key === 'ArrowUp') { active.value = n ? (active.value - 1 + n) % n : 0; e.preventDefault() }
  else if (e.key === 'Enter') {
    e.preventDefault()
    const s = filtered.value[active.value]
    if (s) choose(s)
  } else if (e.key === 'Escape') { e.preventDefault(); close() }
  else if (e.key === 'Tab') close()
}

function onDoc(e) {
  if (!open.value) return
  if (root.value?.contains(e.target) || pop.value?.contains(e.target)) return
  close()
}
function onViewport() { if (open.value) place() }

onMounted(() => {
  document.addEventListener('mousedown', onDoc)
  window.addEventListener('scroll', onViewport, true)
  window.addEventListener('resize', onViewport)
})
onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDoc)
  window.removeEventListener('scroll', onViewport, true)
  window.removeEventListener('resize', onViewport)
})
watch(open, v => { if (v) nextTick(place) })
watch(filtered, () => { if (active.value >= filtered.value.length) active.value = 0 })
</script>

<template>
  <div ref="root" class="ss">
    <div class="ss-box" :class="{ active: open, disabled }" @click="show">
      <input ref="input" class="ss-input" type="text" role="combobox" autocomplete="off"
             :value="text" :disabled="disabled"
             :placeholder="open ? '输入姓名 / 拼音搜索' : (!selected ? placeholder : '')"
             :aria-expanded="open" aria-autocomplete="list"
             @input="onInput" @keydown="onKey"
             @compositionstart="composing = true"
             @compositionend="onCompositionEnd" />
      <button type="button" class="ss-arrow-btn" :class="{ open }" tabindex="-1"
              :aria-label="open ? '收起员工列表' : '展开员工列表'"
              @mousedown.prevent @click.stop="toggleFromArrow">
        <Icon name="arrow" :size="13" class="ss-arrow" />
      </button>
    </div>
    <div v-if="selected && selected.position" class="ss-sub">{{ selected.position }}</div>

    <Teleport to="body">
      <div v-if="open" ref="pop" class="ss-pop" :style="popStyle">
        <div class="ss-list" role="listbox">
          <button v-for="(s, i) in filtered" :key="s.id" type="button" class="ss-opt"
                  role="option" :aria-selected="i === active" :class="{ on: i === active }"
                  @mousedown.prevent @click="choose(s)" @mouseenter="active = i">
            <span class="ss-name">{{ s.name }}</span>
            <span class="ss-acc">{{ s.username }}</span>
          </button>
          <div v-if="!filtered.length" class="ss-empty">
            <b>没有匹配的员工</b>
            试试输入姓名、拼音或账号
          </div>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.ss { width: 100%; }
.ss-box {
  display: flex; align-items: center; gap: 6px;
  height: var(--ctl-h, 36px); padding: 0 8px 0 11px;
  background: var(--surface-3); border: 1px solid var(--line); border-radius: 8px;
  cursor: text; transition: border-color .15s, box-shadow .15s, background .15s;
}
.ss-box:hover { border-color: var(--line-strong); }
.ss-box.active { border-color: var(--accent); box-shadow: 0 0 0 3px var(--accent-soft); background: var(--surface); }
.ss-box.disabled { cursor: not-allowed; opacity: .6; }
.ss-input {
  flex: 1; min-width: 0; height: 100%; padding: 0;
  border: none; background: transparent; outline: none;
  color: var(--text); font-size: var(--fs-sm);
}
.ss-input::placeholder { color: var(--text-3); }
.ss-arrow-btn {
  display: inline-flex; align-items: center; justify-content: center;
  width: 20px; height: 20px; padding: 0; border: none; border-radius: 5px;
  background: transparent; color: var(--text-3); cursor: pointer; flex: 0 0 auto;
}
.ss-arrow-btn:hover { background: var(--surface-2); color: var(--text); }
.ss-arrow { transform: rotate(90deg); transition: transform .15s; }
.ss-arrow-btn.open .ss-arrow { transform: rotate(-90deg); }
.ss-sub { margin-top: 4px; font-size: 11px; color: var(--text-3); padding-left: 2px; }
</style>

<style>
.ss-pop {
  position: fixed; z-index: 900;
  background: var(--surface); border: 1px solid var(--line-strong); border-radius: 10px;
  box-shadow: var(--shadow-pop); overflow: hidden;
}
.ss-list { max-height: 260px; overflow-y: auto; padding: 4px; scrollbar-width: thin; }
.ss-list::-webkit-scrollbar { width: 5px; }
.ss-list::-webkit-scrollbar-thumb { background: var(--line-strong); border-radius: 3px; }
.ss-opt {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  width: 100%; height: 34px; padding: 0 10px; text-align: left;
  border: none; border-radius: 7px; background: transparent;
  color: var(--text); font-size: 13px; cursor: pointer;
}
.ss-opt .ss-acc { font-size: 11.5px; color: var(--text-3); flex: 0 0 auto; }
.ss-opt:hover { background: var(--surface-3); }
.ss-opt.on { background: var(--accent-dim); color: var(--accent-text); }
.ss-opt.on .ss-acc { color: var(--accent-text); opacity: .8; }
.ss-empty { padding: 18px 10px 16px; text-align: center; font-size: 12px; color: var(--text-3); line-height: 1.7; }
.ss-empty b { display: block; color: var(--text-2); font-weight: 600; margin-bottom: 2px; }
</style>
