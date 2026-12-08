<script setup>
const props = defineProps({ name: String, size: { type: [Number, String], default: 20 } })

const ICON = {
  Home: '<path d="M3.2 8.6L10 3.3l6.8 5.3V16a1.3 1.3 0 0 1-1.3 1.3H4.5A1.3 1.3 0 0 1 3.2 16V8.6z"/><path d="M7.9 17.3v-4.5h4.2v4.5"/>',
  PieChart: '<circle cx="10" cy="10" r="7.2"/><path d="M10 2.8V10l5.1 5.1"/>',
  Clock: '<circle cx="10" cy="10" r="7.5"/><path d="M10 5.8v4.4l3 1.8"/>',
  Calendar: '<rect x="3" y="4.5" width="14" height="13" rx="2.5"/><path d="M3 8.5h14M7 2.6v3.8M13 2.6v3.8"/>',
  TrendCharts: '<path d="M3 14.8l4.1-4.6 3 2.4 3.5-4.8 3.2 2"/><path d="M14.4 5.2h2.8v2.8"/>',
  Date: '<rect x="3" y="4.5" width="14" height="13" rx="2.5"/><path d="M3 8.5h14M7 2.6v3.8M13 2.6v3.8"/><circle cx="7.2" cy="12.2" r="1"/>',
  UserGroup: '<circle cx="7.6" cy="6.4" r="3.1"/><path d="M2.2 16.6c0-3 2.4-5.1 5.4-5.1s5.4 2.1 5.4 5.1"/><circle cx="14.6" cy="6.1" r="2.1"/><path d="M14.1 10.4c2.2.2 3.8 1.9 3.8 4.1"/>',
  User: '<circle cx="20" cy="6.9" r="3.1"/><path d="M3.9 17c0-3.4 2.7-5.6 6.1-5.6s6.1 2.2 6.1 5.6"/>',
  Document: '<path d="M5.2 2.6h5.9l3.7 3.7v11.1H5.2z"/><path d="M11 2.6v3.8h3.8M7.6 11h4.8M7.6 14h4.8"/>',
  Role: '<path d="M10 2.6l5.9 2.4v4.8c0 3.9-2.5 6.6-5.9 7.6-3.4-1-5.9-3.7-5.9-7.6V5l5.9-2.4z"/><path d="M7.9 9.9l1.5 1.5 2.9-3"/>',
  Menu: '<path d="M3.6 6.2h12.8M3.6 10h12.8M3.6 13.8h8.6"/>',
  Mail: '<rect x="2.6" y="4.7" width="14.8" height="10.6" rx="1.5"/><path d="M3.3 5.6l6.7 5 6.7-5"/>',
  Config: '<circle cx="10" cy="10" r="2.5"/><path d="M10 2.6v1.9M10 15.5v1.9M2.6 10h1.9M15.5 10h1.9M4.8 4.8l1.3 1.3M13.9 13.9l1.3 1.3M15.2 4.8l-1.3 1.3M6.1 13.9l-1.3 1.3"/>',
  sun: '<circle cx="10" cy="10" r="3.6"/><path d="M10 1.8v2M10 16.2v2M1.8 10h2M16.2 10h2M4.2 4.2l1.4 1.4M14.4 14.4l1.4 1.4M15.8 4.2l-1.4 1.4M5.6 14.4l-1.4 1.4"/>',
  moon: '<path d="M16 11.7A6.6 6.6 0 1 1 8.3 4a5.1 5.1 0 0 0 7.7 7.7z"/>',
  userGear: '<circle cx="7.9" cy="6.1" r="3.1"/><path d="M2.4 16.6c0-3.1 2.4-5.2 5.5-5.2 1 0 1.9.2 2.7.6"/><circle cx="14.4" cy="14" r="1"/><path d="M14.4 11.6l1.9 1.1v2.2l-1.9 1.1-1.9-1.1v-2.2z"/>',
  gear: '<circle cx="10" cy="10" r="4.3"/><circle cx="10" cy="10" r="1.6"/><path d="M10 2.4v2.4M10 15.2v2.4M2.4 10h2.4M15.2 10h2.4M4.7 4.7l1.7 1.7M13.6 13.6l1.7 1.7M15.3 4.7l-1.7 1.7M6.4 13.6l-1.7 1.7"/>',
  padlock: '<rect x="4.3" y="8.4" width="11.4" height="8.4" rx="1.6"/><path d="M7.1 8.4V6.2a2.9 2.9 0 0 1 5.8 0v2.2"/><path d="M10 11.4v2.6"/>',
  userBan: '<circle cx="7.9" cy="6.1" r="3.1"/><path d="M2.4 16.6c0-3.1 2.4-5.2 5.5-5.2 1.2 0 2.3.3 3.2.9"/><circle cx="14.6" cy="13.9" r="3.5"/><path d="M12.1 11.4l5 5"/>',
  userCheck: '<circle cx="7.9" cy="6.1" r="3.1"/><path d="M2.4 16.6c0-3.1 2.4-5.2 5.5-5.2 1.1 0 2.2.3 3.1.8"/><path d="M12.2 14.7l1.7 1.7 3.2-3.6"/>',
  resign: '<circle cx="6.9" cy="4.7" r="1.9"/><path d="M6.9 6.6v4.1"/><path d="M6.9 10.7l-1.8 3.5"/><path d="M6.9 10.7l1.6 3.4"/><path d="M6.9 8.1l3.4 1.3"/><rect x="10.2" y="9.5" width="4.9" height="3.5" rx="0.8"/><path d="M11.4 9.5V8.3h1.9v1.2"/>',
  logout: '<path d="M8.2 3.2H4.6v13.6h3.6"/><path d="M12.2 6.6L15.6 10l-3.4 3.4M15.6 10H8.2"/>',
  plus: '<path d="M10 4.2v11.6M4.2 10h11.6"/>',
  printer: '<path d="M6 7.5V3h8v4.5"/><rect x="3" y="7.5" width="14" height="6" rx="1.5"/><path d="M6 12h8v5H6z"/>',
  download: '<path d="M10 3.5v8.6M6.8 9.4L10 12.6l3.2-3.2M4 15.5h12"/>',
  upload: '<path d="M10 12.6V4M6.8 7.2L10 3.2l3.2 3.2M4 15.5h12"/>',
  search: '<circle cx="8.9" cy="8.9" r="5.2"/><path d="M12.8 12.8l3.6 3.6"/>',
  close: '<path d="M5.2 5.2l9.6 9.6M14.8 5.2l-9.6 9.6"/>',
  edit: '<path d="M6.4 13.6l1-3.1 7.2-7.2 2.1 2.1-7.2 7.2-3.1 1z"/><path d="M13.4 4.4l2.1 2.1"/><path d="M3 17.2h14"/>',
  trash: '<path d="M4 6.2h12M8 6.2V4.4h4v1.8M5.6 6.2l.8 10h7.2l.8-10M8.4 9v4.4M11.6 9v4.4"/>',
  refresh: '<path d="M16.2 10a6.2 6.2 0 1 1-1.9-4.4"/><path d="M16.4 3.2v3.4H13"/>',
  undo: '<path d="M4 10h7.2a4 4 0 0 1 0 8H8"/><path d="M7.4 6.2L3.6 10l3.8 3.8"/>',
  adopt: '<path d="M11.4 2.8l5.8 2.6v4.4c0 3.6-2.4 6.4-5.8 7.8-3.4-1.4-5.8-4.2-5.8-7.8V5.4z"/><path d="M7.8 9.6l1.8 1.8 3.2-3.6"/>',
  save: '<path d="M4.2 3.8h9.2l2.4 2.4v10H4.2z"/><path d="M7 3.8v4.6h6V3.8M7 16.2v-4.6h6v4.6"/>',
  check: '<circle cx="10" cy="10" r="7.4"/><path d="M6.6 10.2l2.4 2.4 4.4-5"/>',
  reject: '<circle cx="10" cy="10" r="7.4"/><path d="M7.4 7.4l5.2 5.2M12.6 7.4l-5.2 5.2"/>',
  eyeOff: '<path d="M3 3l14 14"/><path d="M10 15.2c-5 0-8.2-5.2-8.2-5.2 1-1.7 2.6-3.2 4.3-4"/><path d="M8.1 8.1a2.7 2.7 0 0 0 3.8 3.8"/><path d="M18.2 10c-.7 1.2-1.7 2.3-2.9 3.1"/>',
  eye: '<path d="M1.8 10S5 4.8 10 4.8 18.2 10 18.2 10 15 15.2 10 15.2 1.8 10 1.8 10z"/><circle cx="10" cy="10" r="2.4"/>',
  lock: '<rect x="4.4" y="8.6" width="11.2" height="7.6" rx="1.4"/><path d="M6.8 8.6V6.4a3.2 3.2 0 0 1 6.4 0v2.2"/>',
  unlock: '<rect x="4.4" y="8.6" width="11.2" height="7.6" rx="1.4"/><path d="M6.8 8.6V6.4a3.2 3.2 0 0 1 6.1-1.2"/>',
  key: '<circle cx="6.6" cy="10" r="3.2"/><path d="M9.8 10h6.6M14 10v2.6M16.4 10v1.8"/>',
  history: '<circle cx="10" cy="10" r="6.6"/><path d="M10 6.2V10l2.6 1.6"/>',
  filter: '<path d="M3.4 5.2h13.2l-5 5.8v4.4l-3.2 1.6v-6z"/>',
  hand: '<path d="M7.4 9.2V4.6a1.3 1.3 0 0 1 2.6 0v4.2"/><path d="M10 8.9V3.8a1.3 1.3 0 0 1 2.6 0v5.1"/><path d="M12.6 9.2V5.2a1.3 1.3 0 0 1 2.6 0v6.3c0 3.1-2.2 5.3-5.2 5.3-2.4 0-3.9-1.1-5-3l-1.6-2.8a1.3 1.3 0 0 1 2.2-1.4l1.4 2"/><path d="M4.6 3.2l-1.2-1.2M15.4 3.2l1.2-1.2"/>',
  warn: '<path d="M10 3.2l7 12.4H3z"/><path d="M10 7.6v3.6M10 13.6v.1"/>',
  info: '<circle cx="10" cy="10" r="7.4"/><path d="M10 9v4.4M10 6.4v.1"/>',
  arrow: '<path d="M7.4 4.6L12.8 10l-5.4 5.4"/>',
  battery: '<rect x="2.2" y="6" width="13" height="8" rx="2"/><path d="M17.4 8.6v2.8"/>',
  zoom: '<circle cx="8.9" cy="8.9" r="5.2"/><path d="M12.8 12.8l3.6 3.6M6.4 8.9h5M8.9 6.4v5"/>'
}
const FALLBACK = '<circle cx="10" cy="10" r="6.5"/><path d="M10 6.6v4.2M10 13.4v.1"/>'
</script>

<template>
  <svg :width="size" :height="size" viewBox="0 0 20 20" fill="none" stroke="currentColor"
       stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"
       v-html="ICON[name] || FALLBACK" />
</template>
