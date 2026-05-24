/// <reference types="vite/client" />
import "@vue/runtime-dom"

declare global {
  namespace JSX {
    interface IntrinsicElements {
      [elem: string]: any
    }
  }
}

declare module "@vue/runtime-dom" {
  interface HTMLAttributes {
    [attr: string]: any
  }
}

declare module "*.vue" {
  import type { DefineComponent } from "vue"
  const component: DefineComponent<Record<string, unknown>, Record<string, unknown>, unknown>
  export default component
}

declare module "file-saver" {
  export function saveAs(data: Blob | string, filename?: string, options?: unknown): void
}

declare module "docx" {
  export const Document: unknown
  export const Packer: { toBlob(doc: unknown): Promise<Blob> }
  export const Paragraph: unknown
  export const TextRun: unknown
  export const HeadingLevel: unknown
}

declare module "jspdf" {
  export default class JsPDF {
    constructor(...args: unknown[])
    setFont(...args: unknown[]): void
    text(...args: unknown[]): void
    save(name: string): void
  }
}

declare module "jspdf-autotable" {
  export default function autoTable(doc: unknown, opts: unknown): void
}

declare module "xlsx" {
  export const utils: { book_new(): unknown; aoa_to_sheet(a: unknown[][]): unknown; book_append_sheet(w: unknown, s: unknown, n: string): void }
  export function writeFile(w: unknown, name: string): void
}
