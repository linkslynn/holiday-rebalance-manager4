<script setup>
import { computed, ref } from 'vue'
import Modal from './Modal.vue'
import Icon from './Icon.vue'
import { api, download, getToken } from '../api'
import { toast } from '../store'

const props = defineProps({
  kind: { type: String, required: true },     // overtime | leave
  title: { type: String, default: '批量导入' }
})
const emit = defineEmits(['close', 'done'])

const file = ref(null)
const input = ref(null)
const importing = ref(false)
const result = ref(null)
const templateUrl = computed(() => `/api/${props.kind}/template`)
const templateName = computed(() => (props.kind === 'overtime' ? '加班台账导入模板.xlsx' : '调休台账导入模板.xlsx'))

async function getTemplate() {
  try {
    await download(`/${props.kind}/template`, templateName.value)
    toast('模板已下载，按模板填写后上传')
  } catch (e) { toast(e.message, 'danger') }
}

function pick() { input.value && input.value.click() }
function onFile(e) {
  const f = e.target.files && e.target.files[0]
  e.target.value = ''
  if (!f) return
  if (!/\.xlsx$/i.test(f.name)) { toast('请上传 .xlsx 文件（用系统模板）', 'warn'); return }
  file.value = f
  result.value = null
}

async function doImport() {
  if (!file.value) { toast('请先选择文件', 'warn'); return }
  importing.value = true
  try {
    const fd = new FormData()
    fd.append('file', file.value)
    const res = await fetch(`/api/${props.kind}/import`, {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + getToken() },
      body: fd
    })
    const json = await res.json()
    if (json.code !== 0) throw new Error(json.msg || '导入失败')
    result.value = json.data
    if (json.data.success > 0) emit('done')
    toast(`导入完成：成功 ${json.data.success} 条，失败 ${json.data.failed} 条`,
      json.data.failed ? 'warn' : 'ok', 4000)
  } catch (e) {
    toast(e.message, 'danger')
  } finally {
    importing.value = false
  }
}
</script>

<template>
  <Modal :title="title" width="wide" hide-foot @close="emit('close')">
    <div class="import-steps">
      <div class="step">
        <div class="step-no">1</div>
        <div class="step-body">
          <div class="step-title">下载模板</div>
          <p class="xs muted">模板含填写说明与下拉选项；示例行导入时会自动跳过。</p>
          <button class="btn" @click="getTemplate"><Icon name="download" :size="15" />下载 {{ templateName }}</button>
        </div>
      </div>

      <div class="step">
        <div class="step-no">2</div>
        <div class="step-body">
          <div class="step-title">选择填好的文件</div>
          <p class="xs muted">仅支持 .xlsx；逐行校验，失败行会在下方列出原因，不影响其他行入库。</p>
          <div class="flex gap2" style="align-items:center;flex-wrap:wrap">
            <button class="btn" @click="pick"><Icon name="upload" :size="15" />选择文件</button>
            <span class="sm" :class="file ? 'strong' : 'muted'">{{ file ? file.name : '未选择文件' }}</span>
            <input ref="input" type="file" accept=".xlsx" style="display:none" @change="onFile" />
          </div>
        </div>
      </div>

      <div class="step">
        <div class="step-no">3</div>
        <div class="step-body">
          <div class="step-title">开始导入</div>
          <button class="btn btn-primary" :disabled="!file || importing" @click="doImport">
            {{ importing ? '导入中…' : '导入' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="result" class="import-result">
      <div class="flex gap3" style="flex-wrap:wrap">
        <span class="tag tag-neutral">共 {{ result.total }} 行</span>
        <span class="tag tag-ok">成功 {{ result.success }}</span>
        <span class="tag" :class="result.failed ? 'tag-danger' : 'tag-neutral'">失败 {{ result.failed }}</span>
      </div>
      <div v-if="result.errors && result.errors.length" class="table-wrap" style="margin-top:10px;max-height:280px;overflow:auto">
        <table class="table table-center dialog-table compact">
          <thead><tr><th style="width:90px">Excel 行号</th><th>失败原因</th></tr></thead>
          <tbody>
            <tr v-for="(e, i) in result.errors" :key="i">
              <td class="num">{{ e.row }}</td>
              <td style="text-align:left">{{ e.msg }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-if="result.failed" class="xs muted" style="margin-top:8px">
        提示：修正文件中的失败行后可再次上传，已成功的行不会重复导入（同员工同日同起始时间会被判重）。
      </p>
    </div>

    <template #footer>
      <button class="btn" @click="emit('close')">关闭</button>
    </template>
  </Modal>
</template>

<style>
.import-steps { display: flex; flex-direction: column; gap: 14px; }
.import-steps .step { display: flex; gap: 12px; padding: 12px 14px; border: 1px solid var(--line); border-radius: var(--r-3); background: var(--surface-3); }
.import-steps .step-no {
  width: 24px; height: 24px; border-radius: 50%; flex: 0 0 24px;
  display: flex; align-items: center; justify-content: center;
  background: var(--accent-dim); color: var(--accent-text); font-weight: 700; font-size: 12px;
}
.import-steps .step-body { flex: 1; min-width: 0; }
.import-steps .step-title { font-weight: 600; margin-bottom: 4px; }
.import-result { margin-top: 16px; padding-top: 14px; border-top: 1px solid var(--line); }
</style>
