import type { NoteImage, YoNote } from "./types";

export const isTauri = "__TAURI_INTERNALS__" in window;

export async function openNoteWindow(note: YoNote): Promise<void> {
  const url = `index.html?note=${encodeURIComponent(note.id)}`;
  if (!isTauri) {
    window.open(url, `yoit-${note.id}`, `popup,width=${note.position.width},height=${note.position.height}`);
    return;
  }
  const { WebviewWindow } = await import("@tauri-apps/api/webviewWindow");
  const label = `note-${note.id}`;
  const existing = await WebviewWindow.getByLabel(label);
  if (existing) {
    await existing.show();
    await existing.setFocus();
    return;
  }
  const noteWindow = new WebviewWindow(label, {
    url,
    title: note.title || "YoIt",
    width: note.position.width,
    height: note.position.height,
    x: note.position.x,
    y: note.position.y,
    minWidth: 290,
    minHeight: 320,
    decorations: false,
    alwaysOnTop: note.alwaysOnTop,
    resizable: true,
    shadow: true,
    skipTaskbar: false,
    visible: true,
  });
  noteWindow.once("tauri://error", (event) => console.error("Unable to open note window", event.payload));
}

export async function openImageWindow(noteId: string, image: NoteImage): Promise<void> {
  const url = `index.html?note=${encodeURIComponent(noteId)}&image=${encodeURIComponent(image.id)}`;
  if (!isTauri) {
    window.open(url, `yoit-image-${image.id}`, "popup,width=900,height=700");
    return;
  }
  const { WebviewWindow } = await import("@tauri-apps/api/webviewWindow");
  const label = `image-${noteId}-${image.id}`.replace(/[^a-zA-Z0-9-]/g, "-");
  const existing = await WebviewWindow.getByLabel(label);
  if (existing) {
    await existing.show();
    await existing.setFocus();
    return;
  }
  const imageWindow = new WebviewWindow(label, {
    url,
    title: image.name || "รูปจาก YoIt",
    width: 900,
    height: 700,
    minWidth: 420,
    minHeight: 360,
    decorations: true,
    resizable: true,
    shadow: true,
    visible: true,
  });
  imageWindow.once("tauri://error", (event) => console.error("Unable to open image window", event.payload));
}

export async function setCurrentAlwaysOnTop(value: boolean): Promise<void> {
  if (!isTauri) return;
  const { getCurrentWindow } = await import("@tauri-apps/api/window");
  await getCurrentWindow().setAlwaysOnTop(value);
}

export async function hideCurrentWindow(): Promise<void> {
  if (!isTauri) {
    window.close();
    return;
  }
  const { getCurrentWindow } = await import("@tauri-apps/api/window");
  await getCurrentWindow().hide();
}

export async function minimizeCurrentWindow(): Promise<void> {
  if (!isTauri) return;
  const { getCurrentWindow } = await import("@tauri-apps/api/window");
  await getCurrentWindow().minimize();
}

export async function startWindowGeometryTracking(
  onChange: (geometry: Partial<YoNote["position"]>) => void,
): Promise<() => void> {
  if (!isTauri) return () => undefined;
  const { getCurrentWindow } = await import("@tauri-apps/api/window");
  const current = getCurrentWindow();
  const stopMove = await current.onMoved(({ payload }) => onChange({ x: payload.x, y: payload.y }));
  const stopResize = await current.onResized(({ payload }) => onChange({ width: payload.width, height: payload.height }));
  return () => {
    stopMove();
    stopResize();
  };
}

export async function notify(title: string, body: string): Promise<void> {
  if (isTauri) {
    const { isPermissionGranted, requestPermission, sendNotification } = await import("@tauri-apps/plugin-notification");
    let permission = await isPermissionGranted();
    if (!permission) permission = (await requestPermission()) === "granted";
    if (permission) sendNotification({ title, body });
    return;
  }
  if (!("Notification" in window)) return;
  if (Notification.permission === "default") await Notification.requestPermission();
  if (Notification.permission === "granted") new Notification(title, { body });
}
