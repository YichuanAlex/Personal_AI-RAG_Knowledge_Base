import type { ExposedAPI } from '../preload';

declare global {
  interface Window {
    api: ExposedAPI;
  }
}

export {};
