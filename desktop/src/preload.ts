import { contextBridge, ipcRenderer } from 'electron';
import type {
  IpcChannelName,
  IpcArg,
  IpcReturn,
  VoidArgChannel,
  NonVoidArgChannel,
  PushEventName,
  PushEventPayload,
} from './main/ipc/channels';

// ── Typed invoke ───────────────────────────────────────────────────────

/**
 * Invoke a handler in the main process.
 * - For channels with void arg: `invoke('window:isMaximized')`
 * - For channels with typed arg: `invoke('backend:switchMode', 'remote')`
 */
function invoke<K extends VoidArgChannel>(channel: K): Promise<IpcReturn<K>>;
function invoke<K extends NonVoidArgChannel>(channel: K, arg: IpcArg<K>): Promise<IpcReturn<K>>;
function invoke<K extends IpcChannelName>(channel: K, arg?: IpcArg<K>): Promise<IpcReturn<K>> {
  if (arg === undefined || arg === null) {
    return ipcRenderer.invoke(channel as string);
  }
  return ipcRenderer.invoke(channel as string, arg);
}

// ── Typed send (fire-and-forget) ───────────────────────────────────────

function send<K extends VoidArgChannel>(channel: K): void;
function send<K extends NonVoidArgChannel>(channel: K, arg: IpcArg<K>): void;
function send<K extends IpcChannelName>(channel: K, arg?: IpcArg<K>): void {
  if (arg === undefined || arg === null) {
    ipcRenderer.send(channel as string);
  } else {
    ipcRenderer.send(channel as string, arg);
  }
}

// ── Typed push-event listener ──────────────────────────────────────────

/**
 * Subscribe to a main→renderer push event.
 * Returns an unsubscribe function.
 */
function on<K extends PushEventName>(
  channel: K,
  callback: (payload: PushEventPayload<K>) => void,
): () => void {
  const subscription = (_event: Electron.IpcRendererEvent, payload: PushEventPayload<K>) =>
    callback(payload);
  ipcRenderer.on(channel as string, subscription);
  return () => {
    ipcRenderer.removeListener(channel as string, subscription);
  };
}

// ── Expose to renderer ─────────────────────────────────────────────────

const api = { invoke, send, on };

contextBridge.exposeInMainWorld('api', api);

export type ExposedAPI = typeof api;
