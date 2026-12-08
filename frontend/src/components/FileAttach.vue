<script setup>
import { ref } from 'vue'
import Icon from './Icon.vue'
import Modal from './Modal.vue'
import { api, fileUrl } from '../api'
import { toast } from '../store'

/**
 * 公告附件：支持任意常见文件（单文件 ≤15MB），行式列表 + 预览/下载/删除。
 * 安全：前端先按扩展名与大小过滤，服务端再做扩展名白名单 + 文件头校验。
 */
const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  max: { type: Number, default: 5 },
  label: { type: String, default: '附件文件：' }
})
const emit = defineEmits(['update:modelValue'])

const input = ref(null)
const uploading = ref(false)
const confirmDel = ref(null)

const ALLOW = ['jpg','jpeg','png','gif','webp','bmp','svg','pdf',
  'doc','docx','xls','xlsx','ppt','pptx','txt','csv','md','json','xml',
  'zip','rar','7z','tar','gz','mp4','mov','avi','mkv','mp3','wav','m4a','amr']
const BLOCK = ['exe','bat','cmd','ps1','vbs','js','scr','dll','msi','jar','sh','com','pif','hta','cpl','reg','lnk','apk']

function pick() { input.value && input.value.click() }

async function onFile(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  if (!files.length) return
  if (props.modelValue.length + files.length > props.max) {
    toast(`最多上传 ${props.max} 个附件`, 'warn'); return
  }
  uploading.value = true
  const next = [...props.modelValue]
  for (const f of files) {
    const ext = (f.name.split('.').pop() || '').toLowerCase()
    if (BLOCK.includes(ext)) { toast(`「${f.name}」为可执行文件或脚本，禁止上传`, 'danger'); continue }
    if (!ALLOW.includes(ext)) { toast(`「${f.name}」类型不支持`, 'danger'); continue }
    if (f.size > 15 * 1024 * 1024) { toast(`「${f.name}」超过 15MB，已拦截`, 'danger'); continue }
    try {
      const data = await api.upload(f, 'ANNOUNCEMENT')
      next.push(data)
    } catch (err) {
      toast(err.message, 'danger')
    }
  }
  emit('update:modelValue', next)
  uploading.value = false
}

function isImg(m) { return (m || '').startsWith('image/') }
function isPdf(m) { return (m || '') === 'application/pdf' }
function canPreview(a) { return isImg(a.mime) || isPdf(a.mime) }

function preview(a) {
  if (!canPreview(a)) { toast('该类型不支持在线预览，请下载后查看', 'warn'); return }
  window.open(fileUrl(a.id), '_blank', 'noopener')
}

function download(a) {
  const url = fileUrl(a.id) + (fileUrl(a.id).includes('?') ? '&' : '?') + 'download=1'
  const link = document.createElement('a')
  link.href = url
  link.download = a.fileName
  document.body.appendChild(link)
  link.click()
  link.remove()
}

function askRemove(a) { confirmDel.value = a }
function doRemove() {
  emit('update:modelValue', props.modelValue.filter(x => x.id !== confirmDel.value.id))
  confirmDel.value = null
}
function sizeText(n) {
  if (!n) return ''
  return n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.round(n / 1024) + ' KB'
}
</script>

<template>
  <div class="fa">
    <div class="fa-row">
      <span class="fa-label">{{ label }}</span>
      <button type="button" class="fa-upload" :disabled="uploading" @click="pick">
        <Icon name="upload" :size="14" />{{ uploading ? '上传中…' : '上传文件' }}
      </button>
      <input ref="input" type="file" multiple style="display:none" @change="onFile" />
    </div>

    <ul v-if="modelValue.length" class="fa-list">
      <li v-for="a in modelValue" :key="a.id" class="fa-item">
        <span class="fa-name" :title="a.fileName">{{ a.fileName }}</span>
        <span class="fa-size">{{ sizeText(a.size) }}</span>
        <button type="button" class="fa-ico" title="预览文件" @click="preview(a)"><Icon name="eye" :size="15" /></button>
        <button type="button" class="fa-ico" title="下载" @click="download(a)"><Icon name="download" :size="15" /></button>
        <button type="button" class="fa-ico fa-del" title="删除" @click="askRemove(a)"><Icon name="trash" :size="15" /></button>
      </li>
    </ul>

    <div v-if="!modelValue.length" class="fa-hint">
      支持图片、Office 文档、PDF、压缩包、音视频等，单个文件不超过 15MB；可执行文件与脚本禁止上传。
    </div>

    <Modal v-if="confirmDel" title="确认删除该文件？" width="" hide-foot @close="confirmDel = null">
      <div class="fa-confirm">
        <div class="fa-warn"><Icon name="trash" :size="16" /></div>
        <div>
          <div class="fa-confirm-t">删除后不可恢复</div>
          <div class="sm muted" style="margin-top:4px">{{ confirmDel.fileName }}</div>
        </div>
      </div>
      <div class="flex gap2" style="justify-content:flex-end;margin-top:16px">
        <button class="btn" @click="confirmDel = null">取消</button>
        <button class="btn btn-danger" @click="doRemove">确定</button>
      </div>
    </Modal>
  </div>
</template>

<style scoped>
.fa-row { display: flex; align-items: center; gap: 10px; }
.fa-label { font-size: var(--fs-sm); color: var(--text-2); }
.fa-upload {
  display: inline-flex; align-items: center; gap: 6px;
  height: 30px; padding: 0 12px; border-radius: 6px;
  background: var(--surface-3); border: 1px solid var(--line);
  color: var(--text); font-size: var(--fs-sm); cursor: pointer;
}
.fa-upload:hover { border-color: var(--line-strong); }
.fa-upload:disabled { opacity: .6; cursor: default; }
.fa-list { list-style: none; margin: 8px 0 0; padding: 0 0 0 70px; }
.fa-item { display: flex; align-items: center; gap: 10px; height: 30px; }
.fa-name {
  max-width: 320px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  font-size: var(--fs-sm); color: var(--text);
}
.fa-size { font-size: var(--fs-xs); color: var(--text-3); }
.fa-ico {
  display: inline-flex; align-items: center; justify-content: center;
  width: 24px; height: 24px; border: none; background: transparent;
  color: var(--text-2); cursor: pointer; border-radius: 4px;
}
.fa-ico:hover { background: var(--surface-3); color: var(--text); }
.fa-del:hover { color: var(--danger); }
.fa-hint { padding: 6px 0 0 70px; font-size: var(--fs-xs); color: var(--text-3); }
.fa-confirm { display: flex; gap: 10px; align-items: flex-start; }
.fa-warn { color: var(--warn); margin-top: 2px; }
.fa-confirm-t { font-size: var(--fs-sm); color: var(--text); font-weight: 600; }
</style>
