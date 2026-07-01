import { createRouter, createWebHistory } from 'vue-router'
import ShellLayout from '@/layouts/ShellLayout.vue'
import TasksPage from '@/pages/TasksPage.vue'
import AgentHubPage from '@/components/agents/AgentHubPage.vue'
import SkillsPage from '@/components/skills/SkillsPage.vue'
import AutomationPage from '@/components/automation/AutomationPage.vue'
import FilesPage from '@/components/more/FilesPage.vue'
import ConnectionsPage from '@/components/more/ConnectionsPage.vue'
import DataSourcesPage from '@/components/more/DataSourcesPage.vue'
import MemoriesPage from '@/components/memory/MemoriesPage.vue'
import KnowledgeBasePage from '@/components/knowledge/KnowledgeBasePage.vue'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      component: ShellLayout,
      children: [
        { path: '', redirect: '/session' },
        {
          path: 'session/:sessionId?',
          name: 'session',
          component: TasksPage,
        },
        { path: 'agents', name: 'agents', component: AgentHubPage },
        { path: 'skills', name: 'skills', component: SkillsPage },
        { path: 'automation', name: 'automation', component: AutomationPage },
        { path: 'knowledge', name: 'knowledge', component: KnowledgeBasePage },
        { path: 'more', redirect: '/more/files' },
        { path: 'more/files', name: 'more-files', component: FilesPage },
        { path: 'more/connections', name: 'more-connections', component: ConnectionsPage },
        { path: 'more/data-sources', name: 'more-data-sources', component: DataSourcesPage },
        { path: 'more/memories', name: 'more-memories', component: MemoriesPage },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/session' },
  ],
})

export default router
