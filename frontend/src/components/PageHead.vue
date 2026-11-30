<script setup>
defineProps({ title: String, desc: String })
</script>

<template>
  <div class="page-head">
    <div>
      <div class="page-title">{{ title }}</div>
      <div v-if="desc" class="page-desc">{{ desc }}</div>
    </div>
    <div class="page-actions"><slot name="actions" /></div>
  </div>
</template>
