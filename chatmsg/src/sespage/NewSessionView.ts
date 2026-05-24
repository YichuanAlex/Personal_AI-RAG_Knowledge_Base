import NewSessionViewVue from "./NewSessionView.vue"

export interface NewSessionViewProps {
  worktree: string
  onWorktreeChange: (value: string) => void
}

export class NewSessionView {
  static View = NewSessionViewVue
}
