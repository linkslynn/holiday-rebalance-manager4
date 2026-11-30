<script setup>
import PageHead from '../components/PageHead.vue'
import Icon from '../components/Icon.vue'
</script>

<template>
  <div>
    <PageHead title="无访问权限" desc="当前身份没有该页面的权限，已阻断渲染。" />
    <div class="card">
      <div class="card-body" style="text-align:center;padding:48px 24px">
        <Icon name="lock" :size="40" />
        <div class="t1" style="margin-top:14px;font-size:18px;font-weight:600">你无权访问这个页面</div>
        <div class="sm muted" style="margin-top:6px">如需开通，请联系管理员在「角色与权限」中授予对应模块。</div>
        <button class="btn btn-primary" style="margin-top:18px" @click="$router.push('/dashboard')">返回首页</button>
      </div>
    </div>
  </div>
</template>
