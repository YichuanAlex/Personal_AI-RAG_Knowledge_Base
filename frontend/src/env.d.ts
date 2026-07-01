/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_DEFAULT_WORKSPACE: string
  readonly VITE_DEFAULT_USER_ID?: string
  readonly VITE_DEFAULT_USER_CODE?: string
  readonly VITE_AGENTCC_USER_ID?: string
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
  export const WORKSPACE_NODE_DRAG_MIME: string
  export function buildWorkspaceDragPayload(node: {
    path: string
    name: string
    type: 'dir' | 'file'
  }): string
  export function parseWorkspaceDragPayload(raw: string): {
    path: string
    name: string
    type: 'dir' | 'file'
  } | null
  export function insertWorkspaceFileChip(
    el: HTMLElement,
    inputApi: any,
    triggerStart: number,
    triggerEnd: number,
    path: string,
    name: string,
    type: 'dir' | 'file',
  ): void
  export function insertWorkspaceFileChipAtCaret(
    el: HTMLElement,
    inputApi: any,
    path: string,
    name: string,
    type: 'dir' | 'file',
  ): void
  export interface AgentSkillItem {
    name: string
    description?: string
    [key: string]: any
  }
  export function parseComposerForSubmit(el: HTMLDivElement, serialize: (el: HTMLElement) => string): {
    text: string
    skills: AgentSkillItem[]
    wsChips?: any[]
  }
  export function insertSkillChip(el: HTMLDivElement, skill: AgentSkillItem): void
  export function applySelectedSkillsToPrompt(text: string, skills: AgentSkillItem[]): string
  export function fetchAgentSkills(directory: string, agentName: string, sessionId?: string): Promise<AgentSkillItem[]>
  export function caretRectToAnchor(rect: DOMRect): { left: number; top: number; caretBottom: number }
  export function caretRectToAnchorTopRight(rect: DOMRect): CaretAnchorPoint
  export function getComposerCaretRect(el: HTMLDivElement, caretOffset?: number): DOMRect | null
  export function getMentionTriggerRect(el: HTMLDivElement, triggerStart: number): DOMRect | null
  export function layoutMentionPopupAboveCaret(anchor: {
    left: number
    top: number
    caretBottom: number
  }): { popup: Record<string, string>; beak: Record<string, string> }
  export function layoutMentionPopupAtCaretTopRight(anchor: CaretAnchorPoint): { popup: Record<string, string>; beak: Record<string, string> }
  export type CaretAnchorPoint = { left: number; top: number; right?: number; caretBottom: number }
  export type InlineTriggerSpec = {
    prefix: string
    id: string
    label?: string
    description?: string
    paletteOrder?: number
    interceptEnter?: boolean
    onTrigger: (ctx: any) => any
  }
  export type InlinePopupSlotProps = {
    active: boolean
    triggerId: string | null
    inputEl: HTMLDivElement | null
    inputApi: any
    triggerContext: any
    paletteContext: any
    paletteActiveIndex: number
  }
  export function parseComposerForSubmit(
    el: HTMLElement,
    serialize?: (inputEl: HTMLDivElement) => string,
  ): { text: string; skills: AgentSkillItem[] }
  export function insertSkillChip(el: HTMLElement, skill: AgentSkillItem): void
  export function applySelectedSkillsToPrompt(text: string, skills: AgentSkillItem[]): string
  export function fetchAgentSkills(
    directory: string,
    agentName: string,
    sessionId?: string,
  ): Promise<AgentSkillItem[] | null>
  export type AgentSkillItem = {
    name: string
    description?: string
    bundleId?: string
    category?: string
    trigger?: string
    priority?: number
  }
  export type { SessionPageViewProps, PromptAreaProps } from './SessionPageView.types'
}

// Desktop API bridge — available when running inside Electron
interface Window {
  api?: {
    invoke: (channel: string, ...args: any[]) => Promise<any>
    send: (channel: string, ...args: any[]) => void
    on: (channel: string, callback: (payload: any) => void) => () => void
  }
}
