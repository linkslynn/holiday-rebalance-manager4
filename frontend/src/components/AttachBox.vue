<script setup>
import { ref } from 'vue'
import Icon from './Icon.vue'
import { api, fileUrl } from '../api'
import { toast } from '../store'

const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  bizType: { type: String, default: 'APPEAL' },
  max: { type: Number, default: 6 }
})
const emit = defineEmits(['update:modelValue'])

const input = ref(null)
const uploading = ref(false)
const preview = ref(null)

function pick() { input.value && input.value.click() }

async function onFile(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  if (!files.length) return
  if (props.modelValue.length + files.length > props.max) {
    toast(`最多上传 ${props.max} 张凭证`, 'warn')
    return
  }
  uploading.value = true
  const next = [...props.modelValue]
  for (const f of files) {
    const ext = (f.name.split('.').pop() || '').toLowerCase()
    if (!['jpg', 'jpeg', 'png', 'pdf'].includes(ext)) { toast('仅支持 jpg / png / pdf 格式', 'danger'); continue }
    if (f.size > 15 * 1024 * 1024) { toast(`「${f.name}」超过 15MB，已拦截`, 'danger'); continue }
    try {
      const data = await api.upload(f, props.bizType)
      next.push(data)
    } catch (err) {
      toast(err.message, 'danger')
    }
  }
  emit('update:modelValue', next)
  uploading.value = false
}

function remove(id) {
  emit('update:modelValue', props.modelValue.filter(x => x.id !== id))
}

function isImg(m) { return (m || '').startsWith('image/') }
</script>

<template>
  <div class="att-box">
    <div class="att-list">
      <div v-for="a in modelValue" :key="a.id" class="att-thumb">
        <img v-if="isImg(a.mime)" :src="fileUrl(a.id)" :alt="a.fileName" @click="preview = a" />
        <div v-else class="att-pdf" @click="preview = a">
          <Icon name="Document" :size="18" /><span>PDF</span>
        </div>
        <button class="att-x" title="移除" @click.stop="remove(a.id)">
          <Icon name="close" :size="12" />
        </button>
        <div class="att-name">{{ a.fileName }}</div>
      </div>

      <button v-if="modelValue.length < max" class="att-add" :disabled="uploading" @click="pick" type="button">
        <Icon :name="uploading ? 'refresh' : 'plus'" :size="18" />
        <span>{{ uploading ? '上传中' : '添加凭证' }}</span>
      </button>
    </div>
    <input ref="input" type="file" accept=".jpg,.jpeg,.png,.pdf" multiple style="display:none" @change="onFile" />
    <div class="form-tip">支持 jpg / png / pdf，单张不超过 15MB；打卡截图或领导知情聊天记录</div>

    <teleport to="body">
      <div v-if="preview" class="lb-mask" @click.self="preview = null">
        <div class="lb-panel">
          <div class="lb-head">
            <span class="sm">{{ preview.fileName }}</span>
            <button class="icon-btn" title="关闭" @click="preview = null"><Icon name="close" :size="16" /></button>
          </div>
          <img v-if="isImg(preview.mime)" :src="fileUrl(preview.id)" style="max-width:100%;max-height:70vh" />
          <iframe v-else :src="fileUrl(preview.id)" style="width:min(900px,86vw);height:70vh;border:0;background:#fff"></iframe>
          <div class="lb-foot">
            <span class="xs muted">预览为实时回源、不缓存；关闭后需重新鉴权</span>
            <a class="btn btn-sm" :href="fileUrl(preview.id, true)" target="_blank" rel="noopener">下载</a>
          </div>
        </div>
      </div>
    </teleport>
  </div>
</template>

<style>
.att-box { width: 100%; }
.att-list { display: flex; gap: 10px; flex-wrap: wrap; }
.att-thumb {
  position: relative; width: 92px; height: 92px; border-radius: 10px;
  border: 1px solid var(--line); background: var(--surface-3); overflow: hidden;
}
.att-thumb img { width: 100%; height: 100%; object-fit: cover; cursor: zoom-in; }
.att-thumb .att-name {
  position: absolute; left: 0; right: 0; bottom: 0; padding: 2px 5px;
  font-size: 10px; color: var(--text-2); background: rgba(0,0,0,.55);
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
.att-pdf {
  height: 100%; display: flex; flex-direction: column; align-items: center; justify-content: center;
  gap: 4px; font-size: 11px; color: var(--text-2); cursor: zoom-in;
}
.att-x {
  position: absolute; top: 4px; right: 4px; width: 20px; height: 20px; border-radius: 50%;
  border: none; background: rgba(0,0,0,.62); color: #fff; display: flex;
  align-items: center; justify-content: center; cursor: pointer; z-index: 2;
}
.att-x:hover { background: var(--danger); }
.att-add {
  width: 92px; height: 92px; border-radius: 10px; border: 1px dashed var(--line-strong);
  background: var(--surface-3); color: var(--text-2); font-size: 11px;
  display: flex; flex-direction: column; align-items: center; justify-content: center;
  gap: 4px; cursor: pointer;
}
.att-add:hover { border-color: var(--accent); color: var(--accent-text); }
.lb-mask {
  position: fixed; inset: 0; background: var(--mask); z-index: 9000;
  display: flex; align-items: center; justify-content: center; padding: 20px;
}
.lb-panel {
  background: var(--surface); border: 1px solid var(--line-strong); border-radius: 14px;
  padding: 14px; max-width: min(1000px, 92vw); max-height: 90vh; overflow: auto;
  display: flex; flex-direction: column; gap: 10px;
}
.lb-head { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.lb-foot { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
</style>
