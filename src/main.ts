import "./styles.css";
import { YoCloud } from "./cloud";
import {
  hideCurrentWindow,
  isTauri,
  minimizeCurrentWindow,
  notify,
  openImageWindow,
  openNoteWindow,
  setCurrentAlwaysOnTop,
  startWindowGeometryTracking,
} from "./desktop";
import {
  createNote,
  ensureWelcomeNote,
  getNote,
  listNotes,
  loadFirebaseConfig,
  loadFirebaseEmail,
  removeNote,
  saveNote,
  subscribeNotes,
} from "./store";
import { THEMES, type FirebaseWebConfig, type InkPoint, type InkStroke, type NoteImage, type SyncStatus, type YoNote } from "./types";
import {
  debounce,
  escapeHtml,
  formatReminder,
  imageFileToNoteImage,
  NOTE_CLOUD_LIMIT,
  noteCloudSize,
  plainText,
  sanitizeHtml,
  toDateTimeLocal,
} from "./utils";

const appElement = document.querySelector<HTMLDivElement>("#app");
if (!appElement) throw new Error("Missing #app root");
const app: HTMLDivElement = appElement;

const cloud = new YoCloud();
const noteId = new URLSearchParams(location.search).get("note");
const imageId = new URLSearchParams(location.search).get("image");

void (noteId && imageId ? bootImage(noteId, imageId) : noteId ? bootNote(noteId) : bootDashboard());

const FIRESTORE_FREE_BYTES = 1024 ** 3;

async function bootDashboard(): Promise<void> {
  await ensureWelcomeNote();
  document.body.className = "dashboard-page";
  app.innerHTML = `
    <main class="dashboard-shell">
      <header class="app-header">
        <div class="brand-wrap">
          <div class="brand-mark" aria-hidden="true"><span>Y</span></div>
          <div><p class="eyebrow">MY LITTLE THOUGHTS</p><h1>YoIt!</h1></div>
        </div>
        <div class="header-actions">
          <button class="soft-button" id="app-theme" title="เปลี่ยนบรรยากาศ">🌙 <span>บรรยากาศ</span></button>
          <button class="sync-pill" id="open-sync"><span class="status-dot"></span><span id="sync-label">Local only</span></button>
          <button class="primary-button" id="new-note">＋ โน้ตใหม่</button>
        </div>
      </header>

      <section class="hero-strip">
        <div><span class="hero-spark">✦</span><h2>วันนี้อยากจำอะไรไว้?</h2><p>โน้ตทุกใบอยู่ในเครื่องก่อนเสมอ จะเปิด cloud sync เมื่อพร้อมก็ได้</p></div>
        <button class="open-all-button" id="open-all">เปิดทุกใบ <span>↗</span></button>
      </section>

      <section class="cloud-usage" aria-labelledby="cloud-usage-title">
        <div class="cloud-usage-heading">
          <div><p class="eyebrow">FIREBASE FREE TIER</p><h2 id="cloud-usage-title">พื้นที่ Cloud ของ YoIt</h2></div>
          <strong id="cloud-usage-percent">0%</strong>
        </div>
        <div class="cloud-usage-bar" aria-hidden="true"><span id="cloud-usage-fill"></span></div>
        <div class="cloud-usage-numbers"><span>ใช้ประมาณ <b id="cloud-used">0 B</b></span><span>เหลือประมาณ <b id="cloud-remaining">1.00 GiB</b></span></div>
        <p>เทียบโควตา Firestore ฟรี 1 GiB · อ่าน 50,000/วัน · เขียน 20,000/วัน · ลบ 20,000/วัน · ส่งออก 10 GiB/เดือน</p>
        <small>เป็นค่าประมาณจากเอกสารโน้ต YoIt ในเครื่องนี้ รวมรูปและ GIF แต่ไม่รวมข้อมูลจากแอปอื่นหรือ overhead ของ index ใน Firebase</small>
      </section>

      <section class="notes-section">
        <div class="section-heading"><h2>โต๊ะโน้ตของฉัน</h2><span id="note-count"></span></div>
        <div class="note-grid" id="note-grid"></div>
      </section>
    </main>

    <dialog class="sync-dialog" id="sync-dialog">
      <form method="dialog" class="dialog-card" id="sync-form">
        <div class="dialog-heading"><div><p class="eyebrow">FREE CLOUD SYNC</p><h2>เชื่อม Firebase</h2></div><button class="icon-button" value="cancel" aria-label="ปิด">×</button></div>
        <p class="dialog-help">วาง Web app config จาก Firebase Console แล้วใช้ Email/Password เดียวกันทุกเครื่อง ค่า config เป็น project identifier ไม่ใช่รหัสลับ</p>
        <label>Firebase web config (JSON)
          <textarea id="firebase-config" rows="7" spellcheck="false" placeholder='{"apiKey":"…","authDomain":"…","projectId":"…","appId":"…"}'></textarea>
        </label>
        <div class="two-columns">
          <label>อีเมล<input id="sync-email" type="email" autocomplete="email" required /></label>
          <label>รหัสผ่าน<input id="sync-password" type="password" autocomplete="current-password" minlength="6" /></label>
        </div>
        <p class="dialog-help">ลงชื่อเข้าใช้ครั้งแรกเพียงครั้งเดียว YoIt จะจำอีเมลและสถานะล็อกอินไว้ในเครื่องนี้โดยไม่เก็บรหัสผ่าน</p>
        <label class="check-label"><input id="sync-register" type="checkbox" /> สร้างบัญชีใหม่ครั้งแรก</label>
        <p class="form-message" id="sync-message"></p>
        <div class="dialog-actions"><button class="text-button" type="button" id="disconnect-sync">ออกจากระบบ</button><button class="primary-button" type="submit" value="default">เชื่อมต่อ</button></div>
        <details><summary>Firestore Security Rules ที่ต้องใช้</summary><pre>rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{userId}/{document=**} {
      allow read, write: if request.auth != null
                         && request.auth.uid == userId;
    }
  }
}</pre></details>
      </form>
    </dialog>
    <div class="toast" id="toast" role="status"></div>
  `;

  const grid = required<HTMLDivElement>("#note-grid");
  const dialog = required<HTMLDialogElement>("#sync-dialog");
  const configArea = required<HTMLTextAreaElement>("#firebase-config");
  const emailInput = required<HTMLInputElement>("#sync-email");
  const passwordInput = required<HTMLInputElement>("#sync-password");
  const syncMessage = required<HTMLParagraphElement>("#sync-message");
  const storedConfig = loadFirebaseConfig();
  if (storedConfig) configArea.value = JSON.stringify(storedConfig, null, 2);
  emailInput.value = loadFirebaseEmail();

  const renderGrid = async (): Promise<void> => {
    const notes = await listNotes();
    const allNotes = await listNotes(true);
    renderCloudUsage(allNotes.reduce((total, note) => total + noteCloudSize(note), 0));
    required<HTMLElement>("#note-count").textContent = `${notes.length} ใบ`;
    if (!notes.length) {
      grid.innerHTML = `<button class="empty-state" id="empty-new"><span>✎</span><b>โต๊ะยังว่างอยู่</b><small>แตะเพื่อสร้างโน้ตใบแรก</small></button>`;
      required<HTMLButtonElement>("#empty-new").onclick = () => void addAndOpen();
      return;
    }
    grid.innerHTML = notes.map(noteCard).join("");
    grid.querySelectorAll<HTMLElement>("[data-open-note]").forEach((element) => {
      element.onclick = () => {
        const id = element.dataset.openNote;
        const note = notes.find((item) => item.id === id);
        if (note) void openNoteWindow(note);
      };
    });
    grid.querySelectorAll<HTMLElement>("[data-view-note-image]").forEach((element) => {
      element.onclick = (event) => {
        event.stopPropagation();
        const note = notes.find((item) => item.id === element.dataset.noteId);
        const image = note?.images.find((item) => item.id === element.dataset.viewNoteImage);
        if (note && image) void openImageWindow(note.id, image);
      };
    });
    grid.querySelectorAll<HTMLButtonElement>("[data-delete-note]").forEach((button) => {
      button.onclick = (event) => {
        event.stopPropagation();
        const id = button.dataset.deleteNote;
        if (id && confirm("ย้ายโน้ตใบนี้ออกจากโต๊ะ? การลบจะ sync ไปเครื่องอื่นด้วย")) void removeNote(id);
      };
    });
    grid.querySelectorAll<HTMLButtonElement>("[data-note-theme]").forEach((button) => {
      button.onclick = (event) => {
        event.stopPropagation();
        const id = button.dataset.noteId;
        const nextTheme = button.dataset.noteTheme as YoNote["theme"] | undefined;
        const note = notes.find((item) => item.id === id);
        if (!note || !nextTheme) return;
        note.theme = nextTheme;
        note.updatedAt = Date.now();
        void saveNote(note);
      };
    });
  };

  const addAndOpen = async (): Promise<void> => {
    const note = await createNote();
    await openNoteWindow(note);
  };

  required<HTMLButtonElement>("#new-note").onclick = () => void addAndOpen();
  required<HTMLButtonElement>("#open-all").onclick = async () => {
    for (const note of await listNotes()) await openNoteWindow(note);
  };
  required<HTMLButtonElement>("#open-sync").onclick = () => dialog.showModal();

  const currentAppTheme = localStorage.getItem("yoit.app-theme") ?? "cream";
  document.body.dataset.appTheme = currentAppTheme;
  required<HTMLButtonElement>("#app-theme").onclick = () => {
    const next = document.body.dataset.appTheme === "dusk" ? "cream" : "dusk";
    document.body.dataset.appTheme = next;
    localStorage.setItem("yoit.app-theme", next);
  };

  required<HTMLFormElement>("#sync-form").addEventListener("submit", (event) => {
    event.preventDefault();
    syncMessage.textContent = "";
    try {
      const config = parseFirebaseConfig(configArea.value);
      const email = emailInput.value.trim();
      const password = passwordInput.value;
      if (!email || password.length < 6) throw new Error("กรุณาใส่อีเมลและรหัสผ่านอย่างน้อย 6 ตัวอักษร");
      const register = required<HTMLInputElement>("#sync-register").checked;
      void cloud.connect(config, email, password, register).then(() => {
        passwordInput.value = "";
        dialog.close();
      }).catch((error: unknown) => {
        syncMessage.textContent = friendlyFirebaseError(error);
      });
    } catch (error) {
      syncMessage.textContent = error instanceof Error ? error.message : String(error);
    }
  });

  required<HTMLButtonElement>("#disconnect-sync").onclick = () => {
    void cloud.disconnect();
    dialog.close();
  };

  cloud.onStatus(renderSyncStatus);
  subscribeNotes((change) => {
    void renderGrid();
    if (change.source === "local") void cloud.pushById(change.id);
  });
  await renderGrid();
  await cloud.restore().catch((error: unknown) => showToast(friendlyFirebaseError(error)));
  await checkReminders();
  window.setInterval(() => void checkReminders(), 20_000);
}

function noteCard(note: YoNote): string {
  const palette = note.theme === "custom"
    ? { color: note.customColor, accent: note.customAccent, ink: readableInk(note.customColor) }
    : THEMES[note.theme];
  const image = note.images[0];
  const themeButtons = [
    ...Object.entries(THEMES).map(([id, value]) => ({ id, name: value.name, color: value.color })),
    { id: "custom", name: "Custom", color: note.customColor },
  ].map(({ id, name, color }) => `
    <button type="button" class="note-theme-dot${note.theme === id ? " active" : ""}" data-note-id="${note.id}" data-note-theme="${id}" style="--swatch:${color}" title="เปลี่ยนเป็น ${name}" aria-label="เปลี่ยนสีโน้ตเป็น ${name}"></button>`).join("");
  return `
    <article class="note-card" data-open-note="${note.id}" tabindex="0" style="--note-color:${palette.color};--note-accent:${palette.accent};--note-ink:${palette.ink}">
      <div class="tape" aria-hidden="true"></div>
      <div class="note-card-top"><span>${note.alwaysOnTop ? "📌" : "○"}</span><button data-delete-note="${note.id}" title="ลบ">×</button></div>
      <h3>${escapeHtml(note.title || "ไม่มีชื่อ")}</h3>
      <p>${escapeHtml(plainText(note)).slice(0, 180)}</p>
      ${image ? `<figure class="note-preview-wrap" data-note-id="${note.id}" data-view-note-image="${image.id}" title="เปิดรูปขนาดเต็ม"><img class="note-preview-image" src="${image.dataUrl}" alt="${escapeHtml(image.name)}" />${image.animated || image.mimeType === "image/gif" || image.dataUrl.startsWith("data:image/gif") ? '<figcaption>GIF</figcaption>' : ""}<span class="image-expand-badge">⛶</span></figure>` : ""}
      <div class="note-theme-palette" aria-label="เปลี่ยนสี Post-it">${themeButtons}</div>
      <footer>${note.reminderAt ? `<span>⏰ ${formatReminder(note.reminderAt)}</span>` : "<span>แตะเพื่อเปิด</span>"}<b>↗</b></footer>
    </article>`;
}

async function bootNote(id: string): Promise<void> {
  const initial = await getNote(id);
  if (!initial || initial.deletedAt) {
    app.innerHTML = `<main class="missing-note"><span>🍃</span><h1>ไม่พบโน้ตใบนี้</h1><button onclick="window.close()">ปิด</button></main>`;
    return;
  }
  let note = initial;
  let inkMode = false;
  let activeStroke: InkStroke | null = null;
  let inkColor = "#56442e";
  let inkWidth = 3;
  document.body.className = "note-page";
  app.innerHTML = `
    <main class="sticky-window" id="sticky-window">
      <header class="sticky-titlebar" data-tauri-drag-region>
        <span class="drag-dots" data-tauri-drag-region>⠿</span>
        <input id="note-title" maxlength="80" aria-label="ชื่อโน้ต" />
        <div class="window-actions">
          <button id="pin-note" title="Always on top">📌</button>
          <button id="minimize-note" title="ย่อ">−</button>
          <button id="close-note" title="ซ่อน">×</button>
        </div>
      </header>

      <section class="editor-wrap">
        <div id="rich-editor" class="rich-editor" contenteditable="true" role="textbox" aria-multiline="true"></div>
        <canvas id="ink-canvas" class="ink-canvas" aria-label="พื้นที่เขียนด้วยปากกา"></canvas>
        <div class="image-strip" id="image-strip"></div>
      </section>

      <nav class="format-toolbar" aria-label="จัดรูปแบบข้อความ">
        <button data-format="bold" title="ตัวหนา"><b>B</b></button>
        <button data-format="italic" title="ตัวเอียง"><i>I</i></button>
        <button data-format="underline" title="ขีดเส้นใต้"><u>U</u></button>
        <span class="toolbar-divider"></span>
        ${["#fff38a", "#ffb8cb", "#a9ebc7", "#a9ddff", "#d8c0ff"].map((color) => `<button class="highlight-dot" data-highlight="${color}" style="--highlight:${color}" title="Highlight"></button>`).join("")}
      </nav>

      <footer class="note-toolbar">
        <button id="pen-toggle" title="เขียนด้วยปากกา">✎ <span>วาด</span></button>
        <button id="undo-ink" title="ย้อนเส้นล่าสุด">↶</button>
        <label class="file-button" title="ใส่รูป">▧<input id="image-input" type="file" accept="image/*" multiple /></label>
        <button id="reminder-toggle" title="แจ้งเตือน">⏰</button>
        <select id="theme-select" title="ธีมโน้ต" aria-label="ธีมโน้ต">
          ${Object.entries(THEMES).map(([key, value]) => `<option value="${key}">${value.name}</option>`).join("")}
          <option value="custom">Custom</option>
        </select>
        <div class="toolbar-spacer"></div>
        <span id="save-state">Saved</span>
        <button id="delete-note" class="danger-icon" title="ลบโน้ต">⌫</button>
      </footer>

      <section class="popover" id="reminder-popover" hidden>
        <label>เตือนฉันเมื่อ<input type="datetime-local" id="reminder-at" /></label>
        <div><button id="clear-reminder" class="text-button">ล้าง</button><button id="save-reminder" class="small-primary">ตกลง</button></div>
      </section>

      <section class="popover custom-colors" id="custom-colors" hidden>
        <label>กระดาษ <input id="custom-color" type="color" /></label>
        <label>ขอบ <input id="custom-accent" type="color" /></label>
      </section>

      <section class="ink-tools" id="ink-tools" hidden>
        <input id="ink-color" type="color" value="#56442e" title="สีปากกา" />
        <input id="ink-width" type="range" min="1" max="12" value="3" title="ขนาดปากกา" />
        <button id="clear-ink">ล้างเส้น</button>
      </section>
      <div class="toast note-toast" id="toast" role="status"></div>
    </main>
  `;

  const root = required<HTMLElement>("#sticky-window");
  const titleInput = required<HTMLInputElement>("#note-title");
  const editor = required<HTMLDivElement>("#rich-editor");
  const canvas = required<HTMLCanvasElement>("#ink-canvas");
  const imageStrip = required<HTMLDivElement>("#image-strip");
  const themeSelect = required<HTMLSelectElement>("#theme-select");
  const reminderPopover = required<HTMLElement>("#reminder-popover");
  const customColors = required<HTMLElement>("#custom-colors");
  const inkTools = required<HTMLElement>("#ink-tools");

  titleInput.value = note.title;
  editor.innerHTML = sanitizeHtml(note.html);
  themeSelect.value = note.theme;
  required<HTMLInputElement>("#custom-color").value = note.customColor;
  required<HTMLInputElement>("#custom-accent").value = note.customAccent;
  required<HTMLInputElement>("#reminder-at").value = toDateTimeLocal(note.reminderAt);

  const applyTheme = (): void => {
    const palette = note.theme === "custom"
      ? { color: note.customColor, accent: note.customAccent, ink: readableInk(note.customColor) }
      : THEMES[note.theme];
    root.style.setProperty("--note-color", palette.color);
    root.style.setProperty("--note-accent", palette.accent);
    root.style.setProperty("--note-ink", palette.ink);
    customColors.hidden = note.theme !== "custom";
  };

  const renderImages = (): void => {
    imageStrip.innerHTML = note.images.map((image) => `<figure><img data-view-image="${image.id}" src="${image.dataUrl}" alt="${escapeHtml(image.name)}" title="เปิดรูปขนาดเต็ม" />${image.animated || image.mimeType === "image/gif" || image.dataUrl.startsWith("data:image/gif") ? '<figcaption>GIF · กำลังเล่น</figcaption>' : ""}<span class="image-expand-badge">⛶</span><button data-remove-image="${image.id}" title="เอารูปออก">×</button></figure>`).join("");
    imageStrip.querySelectorAll<HTMLImageElement>("[data-view-image]").forEach((element) => {
      element.onclick = () => {
        const image = note.images.find((item) => item.id === element.dataset.viewImage);
        if (image) void persist().then(() => openImageWindow(note.id, image));
      };
    });
    imageStrip.querySelectorAll<HTMLButtonElement>("[data-remove-image]").forEach((button) => {
      button.onclick = () => {
        note.images = note.images.filter((image) => image.id !== button.dataset.removeImage);
        renderImages();
        queueSave();
      };
    });
  };

  const persist = async (): Promise<void> => {
    note.title = titleInput.value.trim() || "ไม่มีชื่อ";
    note.html = sanitizeHtml(editor.innerHTML);
    note.updatedAt = Date.now();
    required<HTMLElement>("#save-state").textContent = "Saving…";
    await saveNote(note);
    required<HTMLElement>("#save-state").textContent = "Saved ✓";
  };
  const queueSave = debounce(() => void persist(), 300);

  titleInput.oninput = queueSave;
  editor.oninput = queueSave;
  editor.addEventListener("paste", (event) => {
    const imageFiles = [...(event.clipboardData?.files ?? [])].filter((file) => file.type.startsWith("image/"));
    if (imageFiles.length) {
      event.preventDefault();
      void addImages(imageFiles);
    }
  });

  document.querySelectorAll<HTMLButtonElement>("[data-format]").forEach((button) => {
    button.onpointerdown = (event) => event.preventDefault();
    button.onclick = () => {
      document.execCommand(button.dataset.format ?? "", false);
      editor.focus();
      queueSave();
    };
  });
  document.querySelectorAll<HTMLButtonElement>("[data-highlight]").forEach((button) => {
    button.onpointerdown = (event) => event.preventDefault();
    button.onclick = () => {
      document.execCommand("hiliteColor", false, button.dataset.highlight);
      editor.focus();
      queueSave();
    };
  });

  async function addImages(files: File[]): Promise<void> {
    for (const file of files) {
      if (file.size > 15_000_000) {
        showToast(`รูป ${file.name} ใหญ่เกิน 15 MB`);
        continue;
      }
      try {
        const image = await imageFileToNoteImage(file);
        note.images.push(image);
        if (noteCloudSize(note) > NOTE_CLOUD_LIMIT) {
          note.images.pop();
          showToast(`เพิ่ม ${file.name} ไม่ได้: โน้ตจะเกินขนาด sync 880 KB`);
        }
      } catch (error) {
        showToast(error instanceof Error ? error.message : `เพิ่ม ${file.name} ไม่สำเร็จ`);
      }
    }
    renderImages();
    queueSave();
  }

  required<HTMLInputElement>("#image-input").onchange = (event) => {
    const input = event.currentTarget as HTMLInputElement;
    void addImages([...(input.files ?? [])]);
    input.value = "";
  };

  themeSelect.onchange = () => {
    note.theme = themeSelect.value as YoNote["theme"];
    applyTheme();
    queueSave();
  };
  required<HTMLInputElement>("#custom-color").oninput = (event) => {
    note.customColor = (event.currentTarget as HTMLInputElement).value;
    applyTheme();
    queueSave();
  };
  required<HTMLInputElement>("#custom-accent").oninput = (event) => {
    note.customAccent = (event.currentTarget as HTMLInputElement).value;
    applyTheme();
    queueSave();
  };

  required<HTMLButtonElement>("#pin-note").onclick = () => {
    note.alwaysOnTop = !note.alwaysOnTop;
    required<HTMLButtonElement>("#pin-note").classList.toggle("active", note.alwaysOnTop);
    void setCurrentAlwaysOnTop(note.alwaysOnTop);
    queueSave();
  };
  required<HTMLButtonElement>("#pin-note").classList.toggle("active", note.alwaysOnTop);
  required<HTMLButtonElement>("#minimize-note").onclick = () => void minimizeCurrentWindow();
  required<HTMLButtonElement>("#close-note").onclick = () => void hideCurrentWindow();

  required<HTMLButtonElement>("#reminder-toggle").onclick = () => {
    reminderPopover.hidden = !reminderPopover.hidden;
  };
  required<HTMLButtonElement>("#save-reminder").onclick = () => {
    const value = required<HTMLInputElement>("#reminder-at").value;
    note.reminderAt = value ? new Date(value).toISOString() : null;
    note.reminderFiredAt = null;
    reminderPopover.hidden = true;
    queueSave();
    showToast(note.reminderAt ? `จะเตือน ${formatReminder(note.reminderAt)}` : "ไม่ได้ตั้งเวลาเตือน");
  };
  required<HTMLButtonElement>("#clear-reminder").onclick = () => {
    required<HTMLInputElement>("#reminder-at").value = "";
    note.reminderAt = null;
    note.reminderFiredAt = null;
    reminderPopover.hidden = true;
    queueSave();
  };

  required<HTMLButtonElement>("#pen-toggle").onclick = () => {
    inkMode = !inkMode;
    canvas.classList.toggle("drawing", inkMode);
    inkTools.hidden = !inkMode;
    required<HTMLButtonElement>("#pen-toggle").classList.toggle("active", inkMode);
  };
  required<HTMLInputElement>("#ink-color").oninput = (event) => {
    inkColor = (event.currentTarget as HTMLInputElement).value;
  };
  required<HTMLInputElement>("#ink-width").oninput = (event) => {
    inkWidth = Number((event.currentTarget as HTMLInputElement).value);
  };
  required<HTMLButtonElement>("#undo-ink").onclick = () => {
    note.strokes.pop();
    drawInk();
    queueSave();
  };
  required<HTMLButtonElement>("#clear-ink").onclick = () => {
    if (note.strokes.length && confirm("ล้างเส้นปากกาทั้งหมดบนโน้ตใบนี้?")) {
      note.strokes = [];
      drawInk();
      queueSave();
    }
  };

  const pointFromEvent = (event: PointerEvent): InkPoint => {
    const rect = canvas.getBoundingClientRect();
    return {
      x: Math.max(0, Math.min(1, (event.clientX - rect.left) / rect.width)),
      y: Math.max(0, Math.min(1, (event.clientY - rect.top) / rect.height)),
      pressure: event.pressure || 0.5,
    };
  };
  canvas.onpointerdown = (event) => {
    if (!inkMode || event.button !== 0) return;
    canvas.setPointerCapture(event.pointerId);
    activeStroke = { color: inkColor, width: inkWidth, points: [pointFromEvent(event)] };
  };
  canvas.onpointermove = (event) => {
    if (!activeStroke || !canvas.hasPointerCapture(event.pointerId)) return;
    activeStroke.points.push(pointFromEvent(event));
    drawInk(activeStroke);
  };
  canvas.onpointerup = (event) => {
    if (!activeStroke) return;
    activeStroke.points.push(pointFromEvent(event));
    note.strokes.push(activeStroke);
    activeStroke = null;
    drawInk();
    queueSave();
  };
  canvas.onpointercancel = () => {
    activeStroke = null;
    drawInk();
  };

  function drawInk(preview?: InkStroke): void {
    const rect = canvas.getBoundingClientRect();
    const ratio = window.devicePixelRatio || 1;
    const width = Math.max(1, Math.round(rect.width * ratio));
    const height = Math.max(1, Math.round(rect.height * ratio));
    if (canvas.width !== width || canvas.height !== height) {
      canvas.width = width;
      canvas.height = height;
    }
    const context = canvas.getContext("2d");
    if (!context) return;
    context.setTransform(ratio, 0, 0, ratio, 0, 0);
    context.clearRect(0, 0, rect.width, rect.height);
    [...note.strokes, ...(preview ? [preview] : [])].forEach((stroke) => drawStroke(context, stroke, rect.width, rect.height));
  }

  required<HTMLButtonElement>("#delete-note").onclick = () => {
    if (!confirm("ลบโน้ตใบนี้และ sync การลบไปเครื่องอื่น?")) return;
    void removeNote(note.id).then(() => hideCurrentWindow());
  };

  subscribeNotes((change) => {
    if (change.id !== note.id || !change.external) return;
    void getNote(note.id).then((latest) => {
      if (!latest || latest.deletedAt) {
        void hideCurrentWindow();
        return;
      }
      const themeChanged = latest.theme !== note.theme
        || latest.customColor !== note.customColor
        || latest.customAccent !== note.customAccent;
      if (themeChanged) {
        note.theme = latest.theme;
        note.customColor = latest.customColor;
        note.customAccent = latest.customAccent;
        note.updatedAt = Math.max(note.updatedAt, latest.updatedAt);
        themeSelect.value = note.theme;
        required<HTMLInputElement>("#custom-color").value = note.customColor;
        required<HTMLInputElement>("#custom-accent").value = note.customAccent;
        applyTheme();
        showToast("เปลี่ยนสีโน้ตแล้ว ✓");
      } else if (change.source === "remote") {
        showToast("มีข้อมูลใหม่จากอีกเครื่อง—เปิดโน้ตใหม่เพื่อโหลดล่าสุด");
      }
    });
  });
  await setCurrentAlwaysOnTop(note.alwaysOnTop);
  await startWindowGeometryTracking((geometry) => {
    note.position = { ...note.position, ...geometry };
    queueSave();
  });
  new ResizeObserver(() => drawInk()).observe(canvas);
  applyTheme();
  renderImages();
  drawInk();
  window.setInterval(() => void checkSingleReminder(note), 20_000);
}

async function bootImage(ownerNoteId: string, ownerImageId: string): Promise<void> {
  const note = await getNote(ownerNoteId);
  const image = note?.images.find((item) => item.id === ownerImageId);
  if (!note || !image) {
    app.innerHTML = `<main class="missing-note"><span>🖼️</span><h1>ไม่พบรูปนี้</h1><button id="close-image-window">ปิด</button></main>`;
    required<HTMLButtonElement>("#close-image-window").onclick = () => window.close();
    return;
  }
  document.body.className = "image-viewer-page";
  app.innerHTML = `
    <main class="image-viewer-shell">
      <header><div><h1>${escapeHtml(image.name || "รูปจาก YoIt")}</h1><p id="image-details">กำลังอ่านขนาดรูป…</p></div><div><button id="save-image" class="primary-button">⇩ บันทึกลงเครื่อง</button><button id="close-image" class="icon-button" title="ปิด">×</button></div></header>
      <section class="image-viewer-stage"><img id="full-image" src="${image.dataUrl}" alt="${escapeHtml(image.name)}" title="แตะเพื่อสลับระหว่างพอดีจอกับขนาด 100%" /></section>
      <footer>แตะรูปเพื่อดูขนาด 100% · ไฟล์นี้คือรูปต้นฉบับที่เก็บอยู่ในโน้ต</footer>
    </main>`;
  const fullImage = required<HTMLImageElement>("#full-image");
  fullImage.onload = () => {
    required<HTMLElement>("#image-details").textContent = `${fullImage.naturalWidth.toLocaleString()} × ${fullImage.naturalHeight.toLocaleString()} px · ${formatBytes(dataUrlByteSize(image.dataUrl))}`;
  };
  fullImage.onclick = () => fullImage.classList.toggle("actual-size");
  required<HTMLButtonElement>("#save-image").onclick = () => saveImageToDevice(image);
  required<HTMLButtonElement>("#close-image").onclick = () => window.close();
}

function renderCloudUsage(usedBytes: number): void {
  const clamped = Math.max(0, usedBytes);
  const remaining = Math.max(0, FIRESTORE_FREE_BYTES - clamped);
  const percent = Math.min(100, (clamped / FIRESTORE_FREE_BYTES) * 100);
  required<HTMLElement>("#cloud-used").textContent = formatBytes(clamped);
  required<HTMLElement>("#cloud-remaining").textContent = formatBytes(remaining);
  required<HTMLElement>("#cloud-usage-percent").textContent = `${percent < .01 && percent > 0 ? "<0.01" : percent.toFixed(2)}%`;
  required<HTMLElement>("#cloud-usage-fill").style.width = `${clamped > 0 ? Math.max(.35, percent) : 0}%`;
}

function dataUrlByteSize(dataUrl: string): number {
  const comma = dataUrl.indexOf(",");
  if (comma < 0) return 0;
  const encoded = dataUrl.slice(comma + 1);
  return Math.max(0, Math.floor((encoded.length * 3) / 4) - (encoded.endsWith("==") ? 2 : encoded.endsWith("=") ? 1 : 0));
}

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  const units = ["KiB", "MiB", "GiB"];
  let value = bytes;
  let unit = -1;
  do { value /= 1024; unit += 1; } while (value >= 1024 && unit < units.length - 1);
  return `${value.toFixed(value >= 100 ? 0 : value >= 10 ? 1 : 2)} ${units[unit]}`;
}

function saveImageToDevice(image: NoteImage): void {
  const link = document.createElement("a");
  link.href = image.dataUrl;
  link.download = safeImageFileName(image);
  document.body.appendChild(link);
  link.click();
  link.remove();
  showToast("เริ่มบันทึกรูปลงเครื่องแล้ว");
}

function safeImageFileName(image: NoteImage): string {
  const cleaned = (image.name || "yoit-image").replace(/[<>:\"/\\|?*\u0000-\u001f]/g, "_").trim() || "yoit-image";
  if (/\.[a-z0-9]{2,5}$/i.test(cleaned)) return cleaned;
  const extension = image.mimeType === "image/gif" ? ".gif" : image.mimeType === "image/png" ? ".png" : image.mimeType === "image/jpeg" ? ".jpg" : ".webp";
  return `${cleaned}${extension}`;
}

function drawStroke(context: CanvasRenderingContext2D, stroke: InkStroke, width: number, height: number): void {
  if (!stroke.points.length) return;
  context.save();
  context.strokeStyle = stroke.color;
  context.fillStyle = stroke.color;
  context.lineCap = "round";
  context.lineJoin = "round";
  context.lineWidth = stroke.width;
  const first = stroke.points[0];
  if (stroke.points.length === 1) {
    context.beginPath();
    context.arc(first.x * width, first.y * height, stroke.width / 2, 0, Math.PI * 2);
    context.fill();
    context.restore();
    return;
  }
  context.beginPath();
  context.moveTo(first.x * width, first.y * height);
  for (let index = 1; index < stroke.points.length; index += 1) {
    const point = stroke.points[index];
    const previous = stroke.points[index - 1];
    context.lineWidth = stroke.width * (0.55 + point.pressure * 0.9);
    context.quadraticCurveTo(
      previous.x * width,
      previous.y * height,
      ((previous.x + point.x) / 2) * width,
      ((previous.y + point.y) / 2) * height,
    );
    context.stroke();
  }
  context.restore();
}

async function checkReminders(): Promise<void> {
  for (const note of await listNotes()) await checkSingleReminder(note);
}

async function checkSingleReminder(note: YoNote): Promise<void> {
  if (!note.reminderAt || note.reminderFiredAt) return;
  if (new Date(note.reminderAt).getTime() > Date.now()) return;
  note.reminderFiredAt = new Date().toISOString();
  note.updatedAt = Date.now();
  await saveNote(note);
  await notify(`YoIt · ${note.title}`, plainText(note).slice(0, 180));
}

function parseFirebaseConfig(raw: string): FirebaseWebConfig {
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    const match = raw.match(/\{[\s\S]*\}/);
    if (!match) throw new Error("Firebase config ต้องเป็น JSON");
    const jsonLike = match[0]
      .replace(/([,{]\s*)([A-Za-z][A-Za-z0-9]*)(\s*:)/g, '$1"$2"$3')
      .replace(/'/g, '"');
    parsed = JSON.parse(jsonLike);
  }
  const config = parsed as Partial<FirebaseWebConfig>;
  if (!config.apiKey || !config.authDomain || !config.projectId || !config.appId) {
    throw new Error("Config ต้องมี apiKey, authDomain, projectId และ appId");
  }
  return config as FirebaseWebConfig;
}

function renderSyncStatus(status: SyncStatus): void {
  const label = document.querySelector<HTMLElement>("#sync-label");
  const pill = document.querySelector<HTMLElement>("#open-sync");
  if (!label || !pill) return;
  pill.dataset.status = status.state;
  label.textContent = status.state === "online" ? (status.email ?? "Synced")
    : status.state === "connecting" ? "Connecting…"
      : status.state === "error" ? "Sync problem"
        : "Local only";
  if (status.state === "error" && status.message) showToast(status.message);
}

function friendlyFirebaseError(error: unknown): string {
  const message = error instanceof Error ? error.message : String(error);
  if (message.includes("auth/invalid-credential")) return "อีเมลหรือรหัสผ่านไม่ถูกต้อง";
  if (message.includes("auth/email-already-in-use")) return "อีเมลนี้มีบัญชีแล้ว—เอาติ๊กสร้างบัญชีใหม่ออก";
  if (message.includes("auth/operation-not-allowed")) return "โปรดเปิด Email/Password provider ใน Firebase Authentication";
  if (message.includes("permission-denied")) return "Firestore Rules ยังไม่อนุญาตบัญชีนี้ โปรดใช้ Rules ที่แสดงในหน้าต่าง sync";
  return message.replace(/^Firebase:\s*/i, "");
}

function readableInk(background: string): string {
  const hex = background.replace("#", "");
  const normalized = hex.length === 3 ? hex.split("").map((part) => part + part).join("") : hex;
  const red = Number.parseInt(normalized.slice(0, 2), 16);
  const green = Number.parseInt(normalized.slice(2, 4), 16);
  const blue = Number.parseInt(normalized.slice(4, 6), 16);
  return (red * 299 + green * 587 + blue * 114) / 1000 > 145 ? "#3e3526" : "#fffaf0";
}

function required<T extends Element>(selector: string): T {
  const element = document.querySelector<T>(selector);
  if (!element) throw new Error(`Missing required element: ${selector}`);
  return element;
}

let toastTimer: number | undefined;
function showToast(message: string): void {
  const toast = document.querySelector<HTMLElement>("#toast");
  if (!toast) return;
  toast.textContent = message;
  toast.classList.add("show");
  window.clearTimeout(toastTimer);
  toastTimer = window.setTimeout(() => toast.classList.remove("show"), 4500);
}

if (isTauri) document.documentElement.classList.add("is-tauri");
