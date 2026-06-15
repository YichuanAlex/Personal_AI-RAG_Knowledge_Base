import { createApp } from 'vue';
import '/src/renderer/styles/titlebar.css';
import '/src/renderer/styles/statusbar.css';

// Check query parameter to decide which component to mount:
// - No param or ?view=main → mount App (shell: TitleBar + StatusBar + BrowserView area)
// - ?view=settings → mount SettingsPanel (standalone settings page)

const view = new URLSearchParams(window.location.search).get('view');

if (view === 'settings') {
  import('/src/renderer/components/SettingsPanel.vue').then(({ default: SettingsPanel }) => {
    createApp(SettingsPanel).mount('#app');
  });
} else {
  import('/src/renderer/App.vue').then(({ default: App }) => {
    createApp(App).mount('#app');
  });
}
