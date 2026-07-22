import { deleteApp, initializeApp, type FirebaseApp } from "firebase/app";
import {
  browserLocalPersistence,
  createUserWithEmailAndPassword,
  getAuth,
  onAuthStateChanged,
  setPersistence,
  signInWithEmailAndPassword,
  signOut,
  type Auth,
  type User,
} from "firebase/auth";
import {
  collection,
  doc,
  getFirestore,
  onSnapshot,
  setDoc,
  type Firestore,
  type Unsubscribe,
} from "firebase/firestore";
import {
  getNote,
  listNotes,
  loadFirebaseConfig,
  saveFirebaseConfig,
  saveFirebaseEmail,
  saveNote,
} from "./store";
import type { FirebaseWebConfig, SyncStatus, YoNote } from "./types";
import { noteCloudSize } from "./utils";

const FIRESTORE_LIMIT = 900_000;
const FIREBASE_APP_NAME = "yoit-cloud";

export class YoCloud {
  private app: FirebaseApp | null = null;
  private auth: Auth | null = null;
  private db: Firestore | null = null;
  private user: User | null = null;
  private remoteUnsubscribe: Unsubscribe | null = null;
  private authUnsubscribe: Unsubscribe | null = null;
  private listeners = new Set<(status: SyncStatus) => void>();
  private status: SyncStatus = { state: "off" };

  onStatus(listener: (status: SyncStatus) => void): () => void {
    this.listeners.add(listener);
    listener(this.status);
    return () => this.listeners.delete(listener);
  }

  private publish(status: SyncStatus): void {
    this.status = status;
    this.listeners.forEach((listener) => listener(status));
  }

  async restore(): Promise<void> {
    const config = loadFirebaseConfig();
    if (!config) return;
    await this.configure(config);
  }

  async connect(
    config: FirebaseWebConfig,
    email: string,
    password: string,
    register: boolean,
  ): Promise<void> {
    const rememberedEmail = email.trim();
    saveFirebaseEmail(rememberedEmail);
    this.publish({ state: "connecting", email: rememberedEmail, message: "กำลังเชื่อมต่อ…" });
    try {
      await this.configure(config);
      if (!this.auth) throw new Error("Firebase Auth is not available");
      await (register
        ? createUserWithEmailAndPassword(this.auth, rememberedEmail, password)
        : signInWithEmailAndPassword(this.auth, rememberedEmail, password));
      saveFirebaseConfig(config, rememberedEmail);
    } catch (error) {
      const message = error instanceof Error ? error.message : String(error);
      this.publish({ state: "error", email: rememberedEmail, message });
      throw error;
    }
  }

  private async configure(config: FirebaseWebConfig): Promise<void> {
    this.remoteUnsubscribe?.();
    this.authUnsubscribe?.();
    if (this.app) await deleteApp(this.app);
    this.publish({ state: "connecting", message: "กำลังเปิด cloud sync…" });
    // Firebase Auth persists sessions by API key and app name. Keep this name
    // stable so a signed-in user is restored after YoIt is reopened.
    this.app = initializeApp(config, FIREBASE_APP_NAME);
    this.auth = getAuth(this.app);
    this.db = getFirestore(this.app);
    await setPersistence(this.auth, browserLocalPersistence);
    this.authUnsubscribe = onAuthStateChanged(this.auth, (user) => {
      this.user = user;
      if (!user) {
        this.remoteUnsubscribe?.();
        this.remoteUnsubscribe = null;
        this.publish({ state: "off" });
        return;
      }
      this.publish({ state: "online", email: user.email ?? undefined, message: "ซิงก์แล้ว" });
      void this.startRealtime(user);
    });
  }

  private async startRealtime(user: User): Promise<void> {
    if (!this.db) return;
    this.remoteUnsubscribe?.();
    const notesCollection = collection(this.db, "users", user.uid, "notes");
    this.remoteUnsubscribe = onSnapshot(
      notesCollection,
      (snapshot) => {
        snapshot.docChanges().forEach((change) => {
          if (change.type === "removed") return;
          const remote = change.doc.data() as YoNote;
          void this.applyRemote(remote);
        });
      },
      (error) => this.publish({ state: "error", email: user.email ?? undefined, message: error.message }),
    );
    const notes = await listNotes(true);
    await Promise.all(notes.map((note) => this.push(note)));
  }

  private async applyRemote(remote: YoNote): Promise<void> {
    if (!remote?.id || typeof remote.updatedAt !== "number") return;
    const local = await getNote(remote.id);
    if (!local || remote.updatedAt > local.updatedAt) {
      await saveNote(remote, "remote");
    }
  }

  async push(note: YoNote): Promise<void> {
    if (!this.db || !this.user) return;
    if (noteCloudSize(note) > FIRESTORE_LIMIT) {
      this.publish({
        state: "error",
        email: this.user.email ?? undefined,
        message: `โน้ต “${note.title}” ใหญ่เกินขนาดซิงก์ 900 KB (ยังเก็บในเครื่องได้)`,
      });
      return;
    }
    await setDoc(doc(this.db, "users", this.user.uid, "notes", note.id), note);
    this.publish({ state: "online", email: this.user.email ?? undefined, message: "ซิงก์แล้ว" });
  }

  async pushById(id: string): Promise<void> {
    const note = await getNote(id);
    if (note) await this.push(note);
  }

  async disconnect(): Promise<void> {
    this.remoteUnsubscribe?.();
    this.remoteUnsubscribe = null;
    if (this.auth) await signOut(this.auth);
    this.user = null;
    this.publish({ state: "off" });
  }

  isOnline(): boolean {
    return this.status.state === "online";
  }
}
