import { makeNote, type FirebaseWebConfig, type YoNote } from "./types";

const DB_NAME = "yoit-post-it";
const DB_VERSION = 1;
const STORE = "notes";
const CHANNEL = "yoit-notes";
const CONFIG_KEY = "yoit.firebase-config";
const EMAIL_KEY = "yoit.firebase-email";
const channel = new BroadcastChannel(CHANNEL);

export type ChangeSource = "local" | "remote";
export interface NoteChange {
  id: string;
  source: ChangeSource;
  external?: boolean;
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE)) {
        const store = db.createObjectStore(STORE, { keyPath: "id" });
        store.createIndex("updatedAt", "updatedAt");
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

async function withStore<T>(
  mode: IDBTransactionMode,
  operation: (store: IDBObjectStore) => IDBRequest<T>,
): Promise<T> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const transaction = db.transaction(STORE, mode);
    const request = operation(transaction.objectStore(STORE));
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
    transaction.oncomplete = () => db.close();
    transaction.onerror = () => reject(transaction.error);
  });
}

function announce(change: NoteChange): void {
  window.dispatchEvent(new CustomEvent<NoteChange>(CHANNEL, { detail: { ...change, external: false } }));
  channel.postMessage(change);
}

export async function listNotes(includeDeleted = false): Promise<YoNote[]> {
  const notes = await withStore<YoNote[]>("readonly", (store) => store.getAll());
  return notes
    .filter((note) => includeDeleted || !note.deletedAt)
    .sort((a, b) => b.updatedAt - a.updatedAt);
}

export async function getNote(id: string): Promise<YoNote | undefined> {
  return withStore<YoNote | undefined>("readonly", (store) => store.get(id));
}

export async function saveNote(note: YoNote, source: ChangeSource = "local"): Promise<void> {
  await withStore<IDBValidKey>("readwrite", (store) => store.put(note));
  announce({ id: note.id, source });
}

export async function createNote(): Promise<YoNote> {
  const note = makeNote();
  await saveNote(note);
  return note;
}

export async function removeNote(id: string): Promise<void> {
  const note = await getNote(id);
  if (!note) return;
  const now = Date.now();
  await saveNote({ ...note, deletedAt: now, updatedAt: now });
}

export function subscribeNotes(listener: (change: NoteChange) => void): () => void {
  const localListener = (event: Event) => listener((event as CustomEvent<NoteChange>).detail);
  const broadcastListener = (event: MessageEvent<NoteChange>) => listener({ ...event.data, external: true });
  window.addEventListener(CHANNEL, localListener);
  channel.addEventListener("message", broadcastListener);
  return () => {
    window.removeEventListener(CHANNEL, localListener);
    channel.removeEventListener("message", broadcastListener);
  };
}

export async function ensureWelcomeNote(): Promise<void> {
  const notes = await listNotes(true);
  if (notes.length) return;
  const welcome = makeNote();
  welcome.title = "ยินดีต้อนรับสู่ YoIt! 🌼";
  welcome.html = "<p><b>ลากโน้ตนี้ไปไว้ตรงไหนก็ได้</b></p><p>ไฮไลต์ข้อความ วาดด้วยปากกา ใส่รูป และตั้งเตือนได้จากแถบเครื่องมือด้านล่าง</p>";
  await saveNote(welcome);
}

export function loadFirebaseConfig(): FirebaseWebConfig | null {
  try {
    const raw = localStorage.getItem(CONFIG_KEY);
    return raw ? (JSON.parse(raw) as FirebaseWebConfig) : null;
  } catch {
    return null;
  }
}

export function saveFirebaseConfig(config: FirebaseWebConfig, email: string): void {
  localStorage.setItem(CONFIG_KEY, JSON.stringify(config));
  saveFirebaseEmail(email);
}

export function saveFirebaseEmail(email: string): void {
  localStorage.setItem(EMAIL_KEY, email.trim());
}

export function loadFirebaseEmail(): string {
  return localStorage.getItem(EMAIL_KEY) ?? "";
}

export function clearFirebaseConfig(): void {
  localStorage.removeItem(CONFIG_KEY);
  localStorage.removeItem(EMAIL_KEY);
}
