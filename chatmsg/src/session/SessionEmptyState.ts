import SessionEmptyStateVue from "./SessionEmptyState.vue"

export interface SessionEmptyStateProps {
  message: string
  class?: string
}

export class SessionEmptyState {
  static View = SessionEmptyStateVue
}
