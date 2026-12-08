<script setup>
defineProps({ title: String, desc: String })
</script>

<template>
  <div class="page-head">
    <div>
      <div class="page-title">
        {{ title }}
        <slot name="title-extra" />
      </div>
      <div v-if="desc" class="page-desc">{{ desc }}</div>
    </div>
    <div class="page-actions"><slot name="actions" /></div>
  </div>
</template>

<style scoped>
.page-title { display: inline-flex; align-items: center; gap: 6px; }
</style>
