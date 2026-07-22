import type { NoteImage, YoNote } from "./types";

export const NOTE_CLOUD_LIMIT = 880_000;
export const GIF_FILE_LIMIT = 620_000;
export const ORIGINAL_IMAGE_FILE_LIMIT = 620_000;

export function escapeHtml(value: string): string {
  return value.replace(/[&<>'"]/g, (char) => ({
    "&": "&amp;",
    "<": "&lt;",
    ">": "&gt;",
    "'": "&#39;",
    '"': "&quot;",
  })[char] ?? char);
}

export function sanitizeHtml(value: string): string {
  const documentNode = new DOMParser().parseFromString(value, "text/html");
  const allowedTags = new Set(["B", "STRONG", "I", "EM", "U", "S", "MARK", "BR", "P", "DIV", "SPAN"]);
  const walk = (node: Node): void => {
    [...node.childNodes].forEach((child) => {
      if (child.nodeType === Node.ELEMENT_NODE) {
        const element = child as HTMLElement;
        if (!allowedTags.has(element.tagName)) {
          element.replaceWith(...element.childNodes);
          return;
        }
        const backgroundColor = element.style.backgroundColor;
        const color = element.style.color;
        [...element.attributes].forEach((attribute) => element.removeAttribute(attribute.name));
        if (backgroundColor) element.style.backgroundColor = backgroundColor;
        if (color) element.style.color = color;
      }
      walk(child);
    });
  };
  walk(documentNode.body);
  return documentNode.body.innerHTML;
}

export function plainText(note: YoNote): string {
  const documentNode = new DOMParser().parseFromString(note.html, "text/html");
  return documentNode.body.textContent?.trim() || "โน้ตว่าง";
}

export function formatReminder(value: string | null): string {
  if (!value) return "";
  const date = new Date(value);
  if (Number.isNaN(date.valueOf())) return "";
  return new Intl.DateTimeFormat("th-TH", {
    day: "numeric",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
  }).format(date);
}

export async function imageFileToNoteImage(file: File): Promise<NoteImage> {
  const isGif = file.type.toLowerCase() === "image/gif" || file.name.toLowerCase().endsWith(".gif");
  if (isGif) {
    if (file.size > GIF_FILE_LIMIT) {
      throw new Error(`GIF ${file.name} ใหญ่เกิน ${Math.floor(GIF_FILE_LIMIT / 1000)} KB`);
    }
    return {
      id: crypto.randomUUID(),
      dataUrl: await fileToDataUrl(file),
      name: file.name,
      mimeType: "image/gif",
      animated: true,
    };
  }
  if (file.size <= ORIGINAL_IMAGE_FILE_LIMIT && file.type.startsWith("image/")) {
    return {
      id: crypto.randomUUID(),
      dataUrl: await fileToDataUrl(file),
      name: file.name,
      mimeType: file.type || "image/jpeg",
      animated: false,
    };
  }
  const source = await createImageBitmap(file);
  const maxSide = 1280;
  const scale = Math.min(1, maxSide / Math.max(source.width, source.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(source.width * scale));
  canvas.height = Math.max(1, Math.round(source.height * scale));
  canvas.getContext("2d")?.drawImage(source, 0, 0, canvas.width, canvas.height);
  source.close();
  const dataUrl = canvas.toDataURL("image/webp", 0.78);
  return { id: crypto.randomUUID(), dataUrl, name: file.name, mimeType: "image/webp", animated: false };
}

function fileToDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => typeof reader.result === "string" ? resolve(reader.result) : reject(new Error("อ่าน GIF ไม่สำเร็จ"));
    reader.onerror = () => reject(reader.error ?? new Error("อ่าน GIF ไม่สำเร็จ"));
    reader.readAsDataURL(file);
  });
}

export function noteCloudSize(note: YoNote): number {
  return new Blob([JSON.stringify(note)]).size;
}

export function debounce<T extends (...args: never[]) => void>(callback: T, delay: number): T {
  let timer: number | undefined;
  return ((...args: never[]) => {
    window.clearTimeout(timer);
    timer = window.setTimeout(() => callback(...args), delay);
  }) as T;
}

export function toDateTimeLocal(value: string | null): string {
  if (!value) return "";
  const date = new Date(value);
  if (Number.isNaN(date.valueOf())) return "";
  const offset = date.getTimezoneOffset() * 60_000;
  return new Date(date.getTime() - offset).toISOString().slice(0, 16);
}
