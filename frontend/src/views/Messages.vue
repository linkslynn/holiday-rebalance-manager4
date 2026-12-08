<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Modal from '../components/Modal.vue'
import RichEditor from '../components/RichEditor.vue'
import MultiPicker from '../components/MultiPicker.vue'
import AttachBox from '../components/AttachBox.vue'
import FileAttach from '../components/FileAttach.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { toast, isAdmin } from '../store'

const rows = ref([])
const unread = ref(0)
const loading = ref(false)
const current = ref(null)
const composing = ref(false)
const busy = ref(false)
const DRAFT_KEY = 'tx4.draft.announce'
const form = ref({ title: '', bodyHtml: '', scopeType: 'ALL', scope: [] })
function saveDraft() { try { sessionStorage.setItem(DRAFT_KEY, JSON.stringify(form.value)) } catch (e) {} }
function readDraft() {
  try { const v = JSON.parse(sessionStorage.getItem(DRAFT_KEY) || 'null'); return v && (v.title || v.bodyHtml) ? v : null } catch (e) { return null }
}
function clearDraft() { try { sessionStorage.removeItem(DRAFT_KEY) } catch (e) {} }

const targets = ref({ roles: [], positions: [], users: [] })
const kw = ref('')
const shownRows = computed(() => {
  const k = kw.value.trim().toLowerCase()
  if (!k) return rows.value
  return rows.value.filter(r => [
    r.title, r.body, r.content, r.summary, EVENT_LABEL[r.type] || r.type
  ].filter(Boolean).join(' ').toLowerCase().includes(k))
})
const roleOptions = computed(() => (targets.value.roles || []).map(r => ({ value: r.code, label: r.name })))
const positionOptions = computed(() => (targets.value.positions || []).map(p => ({ value: p.name, label: p.name })))
const userOptions = computed(() => (targets.value.users || []).map(u => ({
  value: String(u.id), label: `${u.name}（${u.department || ''}）`
})))
const imgAtts = ref([])

async function load() {
  loading.value = true
  try {
    const d = await api.get('/messages/timeline', {
      limit: 200,
      keyword: kw.value.trim() || undefined
    })
    rows.value = d.rows
    unread.value = d.unread
  } finally { loading.value = false }
}
let kwTimer = null
watch(kw, () => {
  clearTimeout(kwTimer)
  kwTimer = setTimeout(() => { load() }, 300)
})

onMounted(() => {
  watch(form, () => { if (composing.value) saveDraft() }, { deep: true })
})

onMounted(load)

async function open(r) {
  current.value = r
  if (r.kind === 'ANNOUNCEMENT') {
    try { await api.post(`/announcements/${r.id}/read`, {}) } catch (e) {}
  } else if (!r.readAt) {
    try { await api.post(`/messages/${r.id}/read`, {}) } catch (e) {}
  }
  load()
}

async function readAll() {
  try { await api.post('/messages/read-all', {}); toast('已全部标为已读'); load() } catch (e) { toast(e.message, 'danger') }
}

async function openCompose() {
  composing.value = true
  try { targets.value = await api.get('/announcements/targets') } catch (e) {}
}

async function publish() {
  if (!form.value.title.trim() || !form.value.bodyHtml.trim()) { toast('标题与正文都要填写', 'warn'); return }
  busy.value = true
  try {
    let html = form.value.bodyHtml
    const imgs = imgAtts.value.map(a => `<p><img src="/api/attachments/${a.id}" style="max-width:100%" /></p>`).join('')
    await api.post('/announcements', { ...form.value, bodyHtml: html + imgs })
    toast('公告已发布')
    composing.value = false
    clearDraft()
    form.value = { title: '', bodyHtml: '', scopeType: 'ALL', scope: [] }
    imgAtts.value = []
    load()
  } catch (e) { toast(e.message, 'danger') } finally { busy.value = false }
}

const EVENT_LABEL = {
  APPEAL_RESULT: '补录结果', DISPUTE_RESULT: '疑问结果',
  SYSTEM: '系统', ANNOUNCEMENT: '公告'
}
</script>

<template>
  <div>
    <PageHead title="消息">
      <template #title-extra><InfoTooltip content="审批结果、公告与系统通知都在这里；点击标题展开详情。" :max-width="320" /></template>
      <template #actions>
        <input v-model="kw" class="input" placeholder="搜索标题或内容…" style="width:220px" />
        <button class="btn" @click="readAll">全部已读</button>
        <button v-if="isAdmin" class="btn btn-primary" @click="openCompose">
          <Icon name="plus" :size="16" />发布公告
        </button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-head">
        <div class="card-title">消息列表 <span class="card-sub">未读 {{ unread }} 条</span></div>
        <button class="icon-btn" title="刷新" @click="load"><Icon name="refresh" :size="16" /></button>
      </div>
      <div class="card-body" style="padding-top:0">
        <div v-for="r in shownRows" :key="r.kind + r.id" class="msg-row" :class="{ unread: !r.readAt }" @click="open(r)">
          <div class="msg-dot" v-if="!r.readAt"></div>
          <div class="msg-body">
            <div class="msg-title">
              <span class="tag tag-neutral" style="margin-right:8px">{{ EVENT_LABEL[r.type] || r.type }}</span>
              {{ r.title }}
            </div>
            <div class="msg-sub">{{ r.createdAt }}</div>
          </div>
          <Icon name="arrow" :size="16" />
        </div>
        <div v-if="!shownRows.length && !loading" class="empty">
          <div class="t1">{{ kw ? '没有匹配的消息' : '还没有消息' }}</div>
        </div>
      </div>
    </div>

    <Modal v-if="current" :title="current.title" width="wide" hide-foot @close="current = null">
      <div class="sm muted" style="margin-bottom:10px">{{ current.createdAt }}</div>
      <div v-if="current.kind === 'ANNOUNCEMENT'" class="msg-content" v-html="current.content"></div>
      <div v-else class="msg-content" style="white-space:pre-wrap">{{ current.content }}</div>
    </Modal>

    <Modal v-if="composing" title="发布通知公告" width="wide" @close="composing = false" @ok="publish"
           :ok-loading="busy" ok-text="发布">
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>标题</label>
        <input v-model="form.title" class="input" placeholder="一句话说清这条通知" />
      </div>
      <div class="scope-row">
        <div class="form-item">
          <label class="form-label">通知范围</label>
          <select v-model="form.scopeType" class="select" @change="form.scope = []">
            <option value="ALL">全体用户</option>
            <option value="ROLE">按角色</option>
            <option value="POSITION">按岗位</option>
            <option value="USER">指定人员</option>
          </select>
        </div>
        <div v-if="form.scopeType === 'ROLE'" class="form-item">
          <label class="form-label"><span class="req">*</span>选择角色</label>
          <MultiPicker v-model="form.scope" :options="roleOptions" placeholder="搜索或选择角色" />
        </div>
        <div v-else-if="form.scopeType === 'POSITION'" class="form-item">
          <label class="form-label"><span class="req">*</span>选择岗位</label>
          <MultiPicker v-model="form.scope" :options="positionOptions" placeholder="搜索或选择岗位" />
        </div>
        <div v-else-if="form.scopeType === 'USER'" class="form-item">
          <label class="form-label"><span class="req">*</span>选择人员</label>
          <MultiPicker v-model="form.scope" :options="userOptions" placeholder="输入姓名/部门搜索，或点选" />
        </div>
        <div v-else class="form-item">
          <label class="form-label">&nbsp;</label>
          <div class="form-tip">全体在职员工都会收到这条公告</div>
        </div>
      </div>
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>正文（支持 HTML）</label>
        <RichEditor v-model="form.bodyHtml" />
        <div class="form-tip" style="margin-top:6px">
          支持字号、颜色、加粗、列表、缩进、对齐与插图；保存时服务端会过滤脚本等危险内容。
        </div>
        <div class="form-tip">发布后按范围推送给对应员工，可查看已读情况。</div>
      </div>
      <div class="form-item">
        <FileAttach v-model="imgAtts" :max="5" label="附件文件：" />
      </div>
    </Modal>
  </div>
</template>

<style>
.msg-row { display: flex; align-items: center; gap: 12px; padding: 14px 4px; border-bottom: 1px solid var(--line); cursor: pointer; }
.msg-row:last-child { border-bottom: none; }
.msg-row:hover { background: var(--surface-3); }
.msg-dot { width: 7px; height: 7px; border-radius: 50%; background: var(--danger); flex: 0 0 7px; }
.msg-body { flex: 1; min-width: 0; }
.msg-title { font-size: var(--fs-body); font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.msg-sub { font-size: var(--fs-xs); color: var(--text-3); margin-top: 2px; }
.msg-content { font-size: var(--fs-sm); line-height: 1.85; color: var(--text-2); }
.msg-content b, .msg-content strong { color: var(--text); }
.msg-content img { max-width: 100%; border-radius: 8px; }
.scope-row { display: grid; grid-template-columns: 200px 1fr; gap: 0 16px; align-items: start; }
@media (max-width: 760px) { .scope-row { grid-template-columns: 1fr; } }
</style>
