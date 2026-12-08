<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import BanPeriods from '../components/BanPeriods.vue'
import { api } from '../api'
import { toast } from '../store'

/** 规则参数：折算比例、起算时长、禁用时段等，改完即时生效。 */
const configs = ref([])
const loading = ref(true)

async function load() {
  loading.value = true
  try { configs.value = await api.get('/configs') }
  finally { loading.value = false }
}

async function saveConfig(c) {
  try {
    await api.put('/configs/' + c.key, { value: c.value })
    toast(`「${c.label || c.key}」已保存并立即生效：新录入与新重算按新规则执行，历史记录不变`)
  } catch (e) { toast(e.message, 'danger') }
}

function isBanPeriods(key) {
  return key === 'overtime.ban.json' || key === 'leave.ban.json'
}

onMounted(load)
</script>

<template>
  <div>
    <PageHead title="规则参数">
      <template #title-extra><InfoTooltip content="折算系数、起算时长与禁用时段；保存后立即影响新的录入与计算。" :max-width="320" /></template>
      <template #actions>
        <button class="btn" @click="load">刷新</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body" style="padding-top:0">
        <table class="table">
          <thead>
            <tr>
              <th style="width:240px">配置项</th>
              <th style="width:400px">值</th>
              <th>说明</th>
              <th style="width:90px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="c in configs" :key="c.key">
              <td>
                <b>{{ c.label || c.key }}</b>
                <div class="cell-sub mono">{{ c.key }}</div>
              </td>
              <td>
                <BanPeriods v-if="isBanPeriods(c.key)" v-model="c.value" />
                <input v-else v-model="c.value" class="input" />
              </td>
              <td class="sm muted">{{ c.description }}</td>
              <td><button class="btn btn-sm" @click="saveConfig(c)">保存</button></td>
            </tr>
            <tr v-if="!loading && !configs.length">
              <td colspan="4"><div class="empty"><div class="t1">暂无配置项</div></div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>
