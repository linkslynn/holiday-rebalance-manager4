<script setup>
import { onMounted, ref, watch } from 'vue'
import { api, getToken } from '../api'
import { toast } from '../store'

/**
 * 轻量富文本编辑器（公告正文）：
 * 基于 contenteditable + execCommand，覆盖字号/颜色/加粗/列表/缩进/对齐/插图/清除格式。
 * 服务端还有一层 HTML 白名单过滤，这里只负责"能编辑"。
 */
const props = defineProps({ modelValue: { type: String, default: '' } })
const emit = defineEmits(['update:modelValue'])

const box = ref(null)
const uploading = ref(false)

const SIZES = [
  { label: '小', v: '2' }, { label: '正常', v: '3' }, { label: '大', v: '5' }, { label: '特大', v: '6' }
]
const COLORS = ['#1F2937', '#C0333A', '#B25F00', '#2F7D32', '#2F5597', '#7C3AED']

function exec(cmd, val = null) {
  box.value && box.value.focus()
  document.execCommand(cmd, false, val)
  sync()
}

function sync() {
  if (box.value) emit('update:modelValue', box.value.innerHTML)
}

function setSize(v) {
  exec('fontSize', v)
}

async function pickImage(e) {
  const f = e.target.files && e.target.files[0]
  e.target.value = ''
  if (!f) return
  if (!/^image\//.test(f.type)) { toast('请选择图片文件', 'warn'); return }
  uploading.value = true
  try {
    const fd = new FormData()
    fd.append('file', f)
    fd.append('bizType', 'ANNOUNCEMENT')
    const res = await fetch('/api/attachments', {
      method: 'POST', headers: { Authorization: 'Bearer ' + getToken() }, body: fd
    })
    const json = await res.json()
    if (json.code !== 0) throw new Error(json.msg || '上传失败')
    const a = json.data
    exec('insertHTML', `<img src="/api/attachments/${a.id}" alt="${a.fileName}" style="max-width:100%;border-radius:6px" />`)
  } catch (err) {
    toast(err.message, 'danger')
  } finally {
    uploading.value = false
  }
}

onMounted(() => {
  if (box.value) box.value.innerHTML = props.modelValue || ''
})
watch(() => props.modelValue, (v) => {
  if (box.value && v !== box.value.innerHTML) box.value.innerHTML = v || ''
})
</script>

<template>
  <div class="rt">
    <div class="rt-bar">
      <button type="button" title="加粗" @click="exec('bold')"><b>B</b></button>
      <button type="button" title="斜体" @click="exec('italic')"><i>I</i></button>
      <button type="button" title="下划线" @click="exec('underline')"><u>U</u></button>
      <button type="button" title="删除线" @click="exec('strikeThrough')"><s>S</s></button>
      <span class="rt-sep"></span>
      <select class="rt-sel" title="字号" @change="setSize($event.target.value)">
        <option value="">字号</option>
        <option v-for="s in SIZES" :key="s.v" :value="s.v">{{ s.label }}</option>
      </select>
      <span class="rt-colors">
        <button v-for="c in COLORS" :key="c" type="button" class="rt-color" :style="{ background: c }"
                :title="'颜色 ' + c" @click="exec('foreColor', c)"></button>
      </span>
      <span class="rt-sep"></span>
      <button type="button" title="无序列表" @click="exec('insertUnorderedList')">•≡</button>
      <button type="button" title="有序列表" @click="exec('insertOrderedList')">1≡</button>
      <button type="button" title="减少缩进" @click="exec('outdent')">⇤</button>
      <button type="button" title="增加缩进" @click="exec('indent')">⇥</button>
      <span class="rt-sep"></span>
      <button type="button" title="左对齐" @click="exec('justifyLeft')">左</button>
      <button type="button" title="居中" @click="exec('justifyCenter')">中</button>
      <button type="button" title="右对齐" @click="exec('justifyRight')">右</button>
      <span class="rt-sep"></span>
      <label class="rt-img" :class="{ disabled: uploading }">
        {{ uploading ? '上传中…' : '插入图片' }}
        <input type="file" accept="image/*" style="display:none" :disabled="uploading" @change="pickImage" />
      </label>
      <button type="button" title="清除格式" @click="exec('removeFormat')">清除</button>
    </div>
    <div ref="box" class="rt-body" contenteditable="true"
         data-placeholder="在这里排版正文：可选字号、颜色、加粗、列表、缩进、对齐，也可插入图片"
         @input="sync" @blur="sync"></div>
  </div>
</template>

<style>
.rt { border: 1px solid var(--line); border-radius: 8px; background: var(--surface-3); overflow: hidden; }
.rt-bar {
  display: flex; align-items: center; gap: 2px; flex-wrap: wrap;
  padding: 6px 8px; border-bottom: 1px solid var(--line); background: var(--surface);
}
.rt-bar button, .rt-img {
  min-width: 26px; height: 26px; padding: 0 6px; border-radius: 5px; border: 1px solid transparent;
  background: transparent; color: var(--text-2); font-size: 12px; cursor: pointer;
  display: inline-flex; align-items: center; justify-content: center;
}
.rt-bar button:hover, .rt-img:hover { background: var(--surface-3); border-color: var(--line); color: var(--text); }
.rt-img { padding: 0 10px; }
.rt-img.disabled { opacity: .6; cursor: wait; }
.rt-sep { width: 1px; height: 16px; background: var(--line); margin: 0 4px; }
.rt-sel {
  height: 26px; border: 1px solid var(--line); border-radius: 5px;
  background: var(--surface); color: var(--text); font-size: 12px; padding: 0 4px;
}
.rt-colors { display: inline-flex; gap: 3px; margin: 0 4px; }
.rt-color { width: 16px; height: 16px; min-width: 16px; border-radius: 50%; border: 1px solid var(--line-strong); padding: 0; }
.rt-body {
  min-height: 180px; max-height: 420px; overflow-y: auto; padding: 12px 14px;
  background: var(--surface); color: var(--text); font-size: var(--fs-sm); line-height: 1.75;
  outline: none;
}
.rt-body:empty::before { content: attr(data-placeholder); color: var(--text-3); }
.rt-body img { max-width: 100%; }
</style>
