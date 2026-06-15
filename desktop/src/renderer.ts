import { createApp } from 'vue';
import { createRouter, createWebHashHistory } from 'vue-router';
import App from '/src/renderer/App.vue';
import SettingsPanel from '/src/renderer/components/SettingsPanel.vue';
import '/src/renderer/styles/titlebar.css';
import '/src/renderer/styles/settings.css';
import '/src/renderer/styles/statusbar.css';

const routes = [
  { path: '/', component: App },
  { path: '/settings', component: SettingsPanel },
];

const router = createRouter({
  history: createWebHashHistory(),
  routes,
});

const app = createApp({
  template: '<router-view />',
});
app.use(router);
app.mount('#app');
