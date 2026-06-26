// ── Supporting types ──────────────────────────────────────────────────

export type BackendMode = 'local' | 'remote';

export type BackendState = 'stopped' | 'starting' | 'running' | 'error';

export interface BackendStatus {
  mode: BackendMode;
  url: string;
  healthy: boolean;
  state: BackendState;
}

export interface UpdateCheckResult {
  available: boolean;
  version?: string;
  releaseDate?: string;
}

export interface NotifyOptions {
  title: string;
  body: string;
  icon?: string;
  urgency?: 'low' | 'normal' | 'critical';
}

// ── Main → Renderer push event payloads ────────────────────────────────

export interface IpcPushEvents {
  'update:available': { version: string; releaseDate: string };
  'update:progress': { percent: number; transferred: number; total: number };
  'update:downloaded': { version: string };
  'update:error': { message: string };
  'backend:status': BackendStatus;
}

// ── Discriminated union: Renderer → Main invoke / send channels ───────

export interface IpcChannels {
  // Window controls
  'window:minimize': { arg: void; return: void };
  'window:maximize': { arg: void; return: void };
  'window:unmaximize': { arg: void; return: void };
  'window:close': { arg: void; return: void };
  'window:isMaximized': { arg: void; return: boolean };
  'window:reloadChatmsg': { arg: void; return: void };
  'window:toggleDevTools': { arg: void; return: void };

  // Backend management
  'backend:getUrl': { arg: void; return: string };
  'backend:getMode': { arg: void; return: BackendMode };
  'backend:switchMode': { arg: BackendMode; return: string };
  'backend:getStatus': { arg: void; return: BackendStatus };
  'backend:start': { arg: void; return: void };
  'backend:stop': { arg: void; return: void };

  // Config
  'config:getRemoteUrl': { arg: void; return: string };
  'config:setRemoteUrl': { arg: string; return: void };
  'config:getDgspacePath': { arg: void; return: string };
  'config:setDgspacePath': { arg: string; return: void };
  'config:selectDgspacePath': { arg: void; return: string | null };
  'config:getDefaultDgspacePath': { arg: void; return: string };
  'config:getAgentccUrl': { arg: void; return: string };
  'config:setAgentccUrl': { arg: string; return: void };
  'config:getAgentccUserId': { arg: void; return: string };
  'config:setAgentccUserId': { arg: string; return: void };
  'config:getAgentccHospitalSoid': { arg: void; return: string };
  'config:setAgentccHospitalSoid': { arg: string; return: void };
  'backend:restartForConfig': { arg: void; return: BackendStatus };

  // Update lifecycle
  'update:check': { arg: void; return: UpdateCheckResult };
  'update:download': { arg: void; return: void };
  'update:install': { arg: void; return: void };
  'update:getProgress': { arg: void; return: { percent: number } | null };

  // Notifications
  'notify:send': { arg: NotifyOptions; return: void };

  // Settings overlay — toggle BrowserView visibility
  'settings:show': { arg: void; return: void };
  'settings:hide': { arg: void; return: void };
}

// ── Derived utility types ──────────────────────────────────────────────

export type IpcChannelName = keyof IpcChannels;

export type IpcArg<K extends IpcChannelName> = IpcChannels[K]['arg'];

export type IpcReturn<K extends IpcChannelName> = IpcChannels[K]['return'];

/** Channels where the arg type is void (i.e. no argument needed) */
export type VoidArgChannel = {
  [K in IpcChannelName]: IpcArg<K> extends void ? K : never;
}[IpcChannelName];

/** Channels where the arg type is not void */
export type NonVoidArgChannel = Exclude<IpcChannelName, VoidArgChannel>;

// ── Push event derived types ───────────────────────────────────────────

export type PushEventName = keyof IpcPushEvents;

export type PushEventPayload<K extends PushEventName> = IpcPushEvents[K];
