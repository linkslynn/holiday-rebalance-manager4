<script setup>
import { computed, ref, watch } from 'vue'
import Modal from './Modal.vue'
import AttachBox from './AttachBox.vue'
import { api } from '../api'
import { toast, DAY_LABEL } from '../store'

const props = defineProps({
  target: { type: Object, required: true }   // {type:'OT'|'LV', id, no, date, start, end, clock, dayType, remark}
})
const emit = defineEmits(['close', 'done'])

const REASONS = [
  { code: 'DURATION', label: '时长不符' },
  { code: 'DATE', label: '日期不符' },
  { code: 'RATIO', label: '折算系数有误' },
  { code: 'NOT_MINE', label: '该记录不是我的' },
  { code: 'OTHER', label: '其他' }
]

const reason = ref('DURATION')
const remark = ref('')
const atts = ref([])
const submitting = ref(false)
const form = ref({
  date: props.target.date,
  start: props.target.start || '',
  end: props.target.end || '',
  clock: props.target.clock || '',
  dayType: props.target.dayType || 'WORKDAY'
})

watch(reason, () => { remark.value = '' })

const isLv = computed(() => props.target.type === 'LV')
const needAtt = computed(() => ['DURATION', 'DATE'].includes(reason.value))
const needRemark = computed(() => ['RATIO', 'OTHER'].includes(reason.value))
const allGray = computed(() => reason.value === 'NOT_MINE')
const canEditTime = computed(() => reason.value === 'DURATION')
const canEditDate = computed(() => reason.value === 'DATE')
const canEditRatio = computed(() => reason.value === 'RATIO')

const check = computed(() => {
  if (needAtt.value && !atts.value.length) return '该疑问类型必须上传凭证（打卡截图或领导知情聊天记录）'
  if (needRemark.value && !remark.value.trim()) return '该疑问类型必须填写说明'
  if (canEditTime.value && (!form.value.start || !form.value.end)) return '请填写修正后的开始与结束时间'
  if (canEditTime.value && form.value.start >= form.value.end) return '开始时间不能大于或等于结束时间'
  if (canEditDate.value && !form.value.date) return '请选择正确的日期'
  return ''
})

const warnText = computed(() => {
  if (reason.value === 'NOT_MINE') return '请注意！该记录提交后，管理员审核同意后，该记录会被删除。'
  if (reason.value === 'RATIO') return '该部分由系统自动计算。选择折算系数不符时，仅可修改当天日类型，其他字段不可编辑。'
  return ''
})

async function submit() {
  if (check.value) { toast(check.value, 'warn'); return }
  submitting.value = true
  try {
    const proposed = {}
    if (canEditTime.value) { proposed.start = form.value.start; proposed.end = form.value.end; proposed.clock = form.value.clock }
    if (canEditDate.value) proposed.date = form.value.date
    if (canEditRatio.value) proposed.dayType = form.value.dayType
    await api.post('/disputes', {
      targetType: props.target.type,
      targetId: props.target.id,
      reasonType: reason.value,
      remark: remark.value,
      proposed,
      attachmentIds: atts.value.map(a => a.id)
    })
    toast('疑问已提交，等待管理员处理')
    emit('done')
    emit('close')
  } catch (e) {
    toast(e.message, 'danger')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <Modal :title="`对记录提出疑问 · ${target.no || ''}`" width="wide" @close="emit('close')" @ok="submit"
         :ok-loading="submitting" ok-text="提交疑问">
    <div class="alert" style="margin-bottom:14px">
      <span class="icon">i</span>
      <div>原记录：{{ target.date }} {{ target.start || '—' }}-{{ target.end || '—' }}
        <span v-if="target.clock">· 打卡 {{ target.clock }}</span>
        · {{ DAY_LABEL[target.dayType] || target.dayType }}
        <span v-if="isLv">· 时长 {{ target.hours }} h</span>
        <span v-else>· 折算 {{ target.converted }} h</span>
      </div>
    </div>

    <div class="form-item">
      <label class="form-label"><span class="req">*</span>疑问类型</label>
      <select v-model="reason" class="select">
        <option v-for="r in REASONS" :key="r.code" :value="r.code"
                :disabled="isLv && r.code === 'RATIO'">{{ r.label }}</option>
      </select>
    </div>

    <div v-if="warnText" class="form-tip" style="color:var(--warn);margin-bottom:10px">{{ warnText }}</div>

    <!-- 修正值：按类型只放开对应字段 -->
    <div class="form-row">
      <div class="form-item">
        <label class="form-label">{{ isLv ? '调休日期' : '加班日期' }}</label>
        <input v-model="form.date" class="input" type="date" :disabled="!canEditDate" />
        <div v-if="!canEditDate" class="form-tip">当前疑问类型不可修改日期</div>
      </div>
      <div class="form-item" v-if="!isLv">
        <label class="form-label">打卡时间</label>
        <input v-model="form.clock" class="input" type="time" :disabled="!canEditTime" />
      </div>
      <div class="form-item" v-else>
        <label class="form-label">使用时长</label>
        <input class="input" :value="target.hours + ' h'" disabled />
      </div>
    </div>

    <div class="form-row">
      <div class="form-item">
        <label class="form-label">开始时间</label>
        <input v-model="form.start" class="input" type="time" step="1800" :disabled="!canEditTime" />
      </div>
      <div class="form-item">
        <label class="form-label">结束时间</label>
        <input v-model="form.end" class="input" type="time" step="1800" :disabled="!canEditTime" />
      </div>
      <div class="form-item" v-if="!isLv">
        <label class="form-label">日类型（折算系数依据）</label>
        <select v-model="form.dayType" class="select" :disabled="!canEditRatio">
          <option value="WORKDAY">法定工作日（0.5）</option>
          <option value="RESTDAY">法定休息日（1）</option>
          <option value="HOLIDAY">法定节假日（1）</option>
          <option value="MAKEUP">补班日（0.5）</option>
        </select>
        <div v-if="!canEditRatio" class="form-tip">仅「折算系数有误」可修改此项</div>
      </div>
    </div>

    <div class="form-item">
      <label class="form-label">
        <span v-if="needRemark" class="req">*</span>说明
      </label>
      <textarea v-model="remark" class="input" rows="3" :disabled="allGray"
                placeholder="请说明实际情况，便于管理员核对"></textarea>
    </div>

    <div class="form-item">
      <label class="form-label"><span v-if="needAtt" class="req">*</span>凭证附件</label>
      <AttachBox v-model="atts" biz-type="DISPUTE" :max="4" />
      <div class="form-tip" v-if="!needAtt">该疑问类型凭证非必填</div>
    </div>
  </Modal>
</template>
