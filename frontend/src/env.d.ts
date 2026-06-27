/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_DEFAULT_WORKSPACE: string
  readonly VITE_DEFAULT_USER_ID?: string
  readonly VITE_DEFAULT_USER_CODE?: string
  readonly VITE_AGENTCC_USER_ID?: string
  readonly VITE_AGENTCC_HOSPITAL_SOID?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

// agentrt-chat module declaration
declare module 'agentrt-chat' {
  export const ZhDictionary: Record<string, string>
  export function ensureSessionRestAuth(sessionId: string, directory: string): Promise<void>
  export function provideAgentrtSessionDirectory(getter: () => string | undefined): void
  export function resolveQueryFileContent(path: string, directory: string): Promise<string | null>
  export const PromptArea: { View: any }
  export const SessionPageView: any
  export const MDT_EMBED_PENDING_SESSION_ID: string
  export type { SessionPageViewProps, PromptAreaProps } from './SessionPageView.types'
  // ... additional exports can be added as needed
}

// Desktop API bridge — available when running inside Electron
interface Window {
  api?: {
    invoke: (channel: string, ...args: any[]) => Promise<any>
    send: (channel: string, ...args: any[]) => void
    on: (channel: string, callback: (payload: any) => void) => () => void
  }
}
