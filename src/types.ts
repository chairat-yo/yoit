export type ThemeId = "sunny" | "blush" | "mint" | "sky" | "lilac" | "night" | "custom";

export interface InkPoint {
  x: number;
  y: number;
  pressure: number;
}

export interface InkStroke {
  color: string;
  width: number;
  points: InkPoint[];
}

export interface NoteImage {
  id: string;
  dataUrl: string;
  name: string;
  mimeType?: string;
  animated?: boolean;
}

export interface NotePosition {
  x?: number;
  y?: number;
  width: number;
  height: number;
}

export interface YoNote {
  id: string;
  title: string;
  html: string;
  theme: ThemeId;
  customColor: string;
  customAccent: string;
  alwaysOnTop: boolean;
  reminderAt: string | null;
  reminderFiredAt: string | null;
  images: NoteImage[];
  strokes: InkStroke[];
  position: NotePosition;
  createdAt: number;
  updatedAt: number;
  deletedAt: number | null;
}

export interface FirebaseWebConfig {
  apiKey: string;
  authDomain: string;
  projectId: string;
  storageBucket?: string;
  messagingSenderId?: string;
  appId: string;
}

export interface SyncStatus {
  state: "off" | "connecting" | "online" | "error";
  email?: string;
  message?: string;
}

export const THEMES: Record<Exclude<ThemeId, "custom">, { name: string; color: string; accent: string; ink: string }> = {
  sunny: { name: "Sunny", color: "#fff1a8", accent: "#f4b942", ink: "#493b18" },
  blush: { name: "Blush", color: "#ffd8e5", accent: "#ee8faf", ink: "#542b3b" },
  mint: { name: "Mint", color: "#cff4df", accent: "#6dc49a", ink: "#214738" },
  sky: { name: "Sky", color: "#d6edff", accent: "#78b6e5", ink: "#23435a" },
  lilac: { name: "Lilac", color: "#e7dcff", accent: "#aa8be3", ink: "#3d2f5a" },
  night: { name: "Night", color: "#30344a", accent: "#8c92d9", ink: "#f7f1ff" },
};

export function makeNote(): YoNote {
  const now = Date.now();
  return {
    id: crypto.randomUUID(),
    title: "โน้ตใหม่ ✨",
    html: "<p>เขียนอะไรดีนะ…</p>",
    theme: "sunny",
    customColor: "#fff1a8",
    customAccent: "#f4b942",
    alwaysOnTop: true,
    reminderAt: null,
    reminderFiredAt: null,
    images: [],
    strokes: [],
    position: { width: 390, height: 470 },
    createdAt: now,
    updatedAt: now,
    deletedAt: null,
  };
}
