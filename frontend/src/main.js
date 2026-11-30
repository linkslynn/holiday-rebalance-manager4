import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import './styles/proto.css'
import './styles/responsive.css'
import { boot } from './store'

boot().finally(() => {
  createApp(App).use(router).mount('#app')
})
