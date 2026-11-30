<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Modal from '../components/Modal.vue'
import AttachBox from '../components/AttachBox.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { toast, isAdmin } from '../store'

const rows = ref([])
const unread = ref(0)
const loading = ref(false)
const current = ref(null)
const composing = ref(false)
const busy = ref(false)
const form = ref({ title: '', bodyHtml: '', scopeType: 'ALL', scope: [] })
const targets = ref({ roles: [], positions: [], users: [] })
const imgAtts = ref([])

async function load() {
  loading.value = true
  try {
    const d = await api.get('/messages/timeline', { limit: 40 })
    rows.value = d.rows
    unread.value = d.unread
  } finally { loading.value = false }
}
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
    <PageHead title="消息" desc="审批结果、公告与系统通知都在这里；点击标题展开详情。">
      <template #actions>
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
        <div v-for="r in rows" :key="r.kind + r.id" class="msg-row" :class="{ unread: !r.readAt }" @click="open(r)">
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
        <div v-if="!rows.length && !loading" class="empty"><div class="t1">还没有消息</div></div>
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
      <div class="form-item">
        <label class="form-label">通知范围</label>
        <select v-model="form.scopeType" class="select" style="width:200px">
          <option value="ALL">全体用户</option>
          <option value="ROLE">按角色</option>
          <option value="POSITION">按岗位</option>
          <option value="USER">指定人员</option>
        </select>
      </div>
      <div v-if="form.scopeType === 'ROLE'" class="form-item">
        <label class="form-label">选择角色</label>
        <select v-model="form.scope" class="select" multiple size="3">
          <option v-for="r in targets.roles" :key="r.code" :value="r.code">{{ r.name }}</option>
        </select>
      </div>
      <div v-if="form.scopeType === 'POSITION'" class="form-item">
        <label class="form-label">选择岗位</label>
        <select v-model="form.scope" class="select" multiple size="4">
          <option v-for="p in targets.positions" :key="p.name" :value="p.name">{{ p.name }}</option>
        </select>
      </div>
      <div v-if="form.scopeType === 'USER'" class="form-item">
        <label class="form-label">选择人员</label>
        <select v-model="form.scope" class="select" multiple size="5">
          <option v-for="u in targets.users" :key="u.id" :value="String(u.id)">{{ u.name }}（{{ u.department }}）</option>
        </select>
      </div>
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>正文（支持 HTML）</label>
        <textarea v-model="form.bodyHtml" class="input" rows="7"
                  placeholder="<p>支持 <b>加粗</b>、<ul><li>列表</li></ul>，也可在此上传图片"></textarea>
        <div class="form-tip">发布后按范围推送给对应员工，可查看已读情况。</div>
      </div>
      <div class="form-item">
        <label class="form-label">配图</label>
        <AttachBox v-model="imgAtts" biz-type="ANNOUNCEMENT" :max="3" />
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
</style>
