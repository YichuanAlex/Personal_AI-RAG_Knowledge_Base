import type { InlineTriggerSpec } from 'agentrt-chat'

/** 非群组会话时 @ 触发工作空间文件/文件夹选择 */
export function createWorkspaceInlineTriggers(): InlineTriggerSpec[] {
  return [
    {
      prefix: '@',
      id: 'workspace-file-mention',
      label: '@ 工作空间',
      description: '引用工作空间文件或文件夹',
      paletteOrder: 10,
      interceptEnter: true,
      onTrigger: () => {
        /* void → 打开 WorkspaceFileMentionPopup */
      },
    },
  ]
}
