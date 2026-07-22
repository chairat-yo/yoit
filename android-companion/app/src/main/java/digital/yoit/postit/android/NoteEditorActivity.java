package digital.yoit.postit.android;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.Html;
import android.text.InputType;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

public class NoteEditorActivity extends Activity {
    public static final String EXTRA_NOTE_ID = "note_id";
    public static final String EXTRA_NEW_NOTE = "new_note";

    private static final int PICK_IMAGE = 41;
    private static final int CLOUD_PAYLOAD_LIMIT = 880_000;
    private static final int GIF_FILE_LIMIT = 620_000;
    private static final int[] HIGHLIGHTS = {
        Color.rgb(255, 243, 138), Color.rgb(255, 184, 203), Color.rgb(169, 235, 199),
        Color.rgb(169, 221, 255), Color.rgb(216, 192, 255)
    };
    private static final int[] PEN_COLORS = {
        Color.rgb(86, 68, 46), Color.rgb(28, 28, 28), Color.rgb(210, 67, 67),
        Color.rgb(49, 104, 177), Color.rgb(45, 132, 90)
    };

    private FirebaseFirestore db;
    private FirebaseUser user;
    private DocumentReference document;
    private String noteId;
    private Map<String, Object> note = new HashMap<>();
    private final List<Map<String, Object>> images = new ArrayList<>();
    private final Handler saveHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoSave = () -> save(false);

    private LinearLayout noteCard;
    private EditText titleInput;
    private EditText bodyInput;
    private LinearLayout imageStrip;
    private InkView inkView;
    private Spinner themeSpinner;
    private CheckBox pinCheck;
    private TextView reminderText;
    private TextView saveState;
    private Button penButton;
    private Button penWidthButton;
    private String theme = "sunny";
    private String customColor = "#FFF1A8";
    private String customAccent = "#F4B942";
    private String reminderAt;
    private boolean listenersReady;
    private boolean saveInProgress;
    private boolean saveAgain;
    private boolean finishAfterSave;
    private OnBackInvokedCallback backCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = this::handleBack;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
        db = FirebaseFirestore.getInstance();
        user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(this, "กรุณาเข้าสู่ระบบก่อน", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        showLoading();
        if (getIntent().getBooleanExtra(EXTRA_NEW_NOTE, false)) {
            noteId = UUID.randomUUID().toString();
            document = noteDocument();
            note = makeNote(noteId);
            buildEditor();
            return;
        }
        noteId = getIntent().getStringExtra(EXTRA_NOTE_ID);
        if (noteId == null || noteId.trim().isEmpty()) {
            finish();
            return;
        }
        document = noteDocument();
        document.get()
            .addOnSuccessListener(snapshot -> {
                if (!snapshot.exists() || snapshot.getData() == null || snapshot.get("deletedAt") != null) {
                    Toast.makeText(this, "ไม่พบโน้ตใบนี้", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                note = new HashMap<>(snapshot.getData());
                buildEditor();
            })
            .addOnFailureListener(error -> {
                Toast.makeText(this, "เปิดโน้ตไม่สำเร็จ: " + error.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                finish();
            });
    }

    private DocumentReference noteDocument() {
        return db.collection("users").document(user.getUid()).collection("notes").document(noteId);
    }

    private void showLoading() {
        TextView loading = text("กำลังเปิด post-it…", 18, Color.rgb(76, 67, 56));
        loading.setGravity(Gravity.CENTER);
        loading.setBackgroundColor(Color.rgb(255, 250, 240));
        setContentView(loading);
    }

    @SuppressWarnings("unchecked")
    private void buildEditor() {
        theme = stringValue(note.get("theme"), "sunny");
        customColor = stringValue(note.get("customColor"), "#FFF1A8");
        customAccent = stringValue(note.get("customAccent"), "#F4B942");
        reminderAt = nullableString(note.get("reminderAt"));
        images.clear();
        Object rawImages = note.get("images");
        if (rawImages instanceof List<?>) {
            for (Object item : (List<?>) rawImages) {
                if (item instanceof Map<?, ?>) images.add(new HashMap<>((Map<String, Object>) item));
            }
        }

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.rgb(255, 250, 240));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(14), dp(16), dp(14), dp(10));
        Button back = compactButton("‹", Color.TRANSPARENT, Color.rgb(62, 56, 49));
        TextView heading = text("แก้ไข Post-it", 20, Color.rgb(62, 56, 49));
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        Button save = compactButton("บันทึก", Color.rgb(255, 115, 92), Color.WHITE);
        topBar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        topBar.addView(heading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        topBar.addView(save, new LinearLayout.LayoutParams(dp(90), dp(44)));
        page.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(4), dp(14), dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        noteCard = new LinearLayout(this);
        noteCard.setOrientation(LinearLayout.VERTICAL);
        noteCard.setPadding(dp(14), dp(14), dp(14), dp(16));
        content.addView(noteCard, margin(0, 0, 0, 12));

        titleInput = new EditText(this);
        titleInput.setSingleLine(true);
        titleInput.setMaxLines(1);
        titleInput.setText(stringValue(note.get("title"), "โน้ตใหม่ ✨"));
        titleInput.setHint("ชื่อโน้ต");
        titleInput.setTextSize(21);
        titleInput.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleInput.setBackgroundColor(Color.TRANSPARENT);
        titleInput.setPadding(dp(4), 0, dp(4), dp(8));
        noteCard.addView(titleInput, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout editorFrame = new FrameLayout(this);
        bodyInput = new EditText(this);
        bodyInput.setGravity(Gravity.TOP | Gravity.START);
        bodyInput.setTextSize(17);
        bodyInput.setLineSpacing(0, 1.22f);
        bodyInput.setHint("เขียนอะไรดีนะ…");
        bodyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        bodyInput.setBackgroundColor(Color.TRANSPARENT);
        bodyInput.setPadding(dp(5), dp(8), dp(5), dp(8));
        Spanned richText = Html.fromHtml(stringValue(note.get("html"), ""), Html.FROM_HTML_MODE_LEGACY);
        bodyInput.setText(richText);
        editorFrame.addView(bodyInput, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        inkView = new InkView(this);
        inkView.load(note.get("strokes"));
        inkView.setDrawingEnabled(false);
        editorFrame.addView(inkView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        noteCard.addView(editorFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(330)));

        imageStrip = new LinearLayout(this);
        imageStrip.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView imageScroll = new HorizontalScrollView(this);
        imageScroll.setHorizontalScrollBarEnabled(false);
        imageScroll.addView(imageStrip, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        noteCard.addView(imageScroll, margin(0, 8, 0, 0));

        content.addView(sectionLabel("จัดรูปแบบข้อความ"));
        content.addView(formatToolbar(), margin(0, 5, 0, 12));
        content.addView(sectionLabel("เครื่องมือโน้ต"));
        content.addView(noteToolbar(), margin(0, 5, 0, 12));

        pinCheck = new CheckBox(this);
        pinCheck.setText("📌 ปักหมุดบน Desktop");
        pinCheck.setTextSize(15);
        pinCheck.setChecked(booleanValue(note.get("alwaysOnTop"), true));
        content.addView(pinCheck);

        reminderText = text("", 14, Color.rgb(111, 94, 74));
        content.addView(reminderText, margin(0, 4, 0, 8));

        LinearLayout reminderRow = new LinearLayout(this);
        Button setReminder = button("⏰ ตั้งวันและเวลา", Color.rgb(238, 229, 213), Color.rgb(70, 62, 52));
        Button clearReminder = button("ล้างเตือน", Color.TRANSPARENT, Color.rgb(180, 75, 67));
        reminderRow.addView(setReminder, new LinearLayout.LayoutParams(0, dp(48), 1));
        reminderRow.addView(clearReminder, weightedMargin(8));
        content.addView(reminderRow, margin(0, 0, 0, 12));

        saveState = text("พร้อมแก้ไข", 13, Color.rgb(120, 106, 88));
        saveState.setGravity(Gravity.CENTER);
        content.addView(saveState, margin(0, 0, 0, 10));

        Button delete = button("ย้ายโน้ตนี้ออกจากโต๊ะ", Color.rgb(255, 227, 223), Color.rgb(161, 66, 58));
        content.addView(delete, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        setContentView(page);
        applyTheme();
        renderImages();
        renderReminder();

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) { queueSave(); }
        };
        titleInput.addTextChangedListener(watcher);
        bodyInput.addTextChangedListener(watcher);
        pinCheck.setOnCheckedChangeListener((buttonView, checked) -> queueSave());
        inkView.setOnInkChangedListener(this::queueSave);
        back.setOnClickListener(view -> save(true));
        save.setOnClickListener(view -> save(false));
        setReminder.setOnClickListener(view -> chooseReminder());
        clearReminder.setOnClickListener(view -> {
            reminderAt = null;
            note.put("reminderFiredAt", null);
            renderReminder();
            queueSave();
        });
        delete.setOnClickListener(view -> confirmDelete());
        listenersReady = true;
    }

    private View formatToolbar() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Button bold = formatButton("B");
        bold.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        Button italic = formatButton("I");
        italic.setTypeface(Typeface.DEFAULT, Typeface.ITALIC);
        Button underline = formatButton("U̲");
        row.addView(bold);
        row.addView(italic, smallLeftMargin());
        row.addView(underline, smallLeftMargin());
        bold.setOnClickListener(view -> applySpan(new StyleSpan(Typeface.BOLD)));
        italic.setOnClickListener(view -> applySpan(new StyleSpan(Typeface.ITALIC)));
        underline.setOnClickListener(view -> applySpan(new UnderlineSpan()));
        for (int color : HIGHLIGHTS) {
            Button highlight = formatButton("●");
            highlight.setTextColor(color);
            highlight.setTextSize(24);
            highlight.setContentDescription("Highlight " + NoteTheme.hex(color));
            highlight.setOnClickListener(view -> applySpan(new BackgroundColorSpan(color)));
            row.addView(highlight, smallLeftMargin());
        }
        Button clear = formatButton("ล้างสี");
        clear.setOnClickListener(view -> clearHighlight());
        row.addView(clear, smallLeftMargin());
        scroll.addView(row, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        return scroll;
    }

    private View noteToolbar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        penButton = compactButton("✎ วาด", Color.rgb(238, 229, 213), Color.rgb(70, 62, 52));
        Button undo = compactButton("↶ ย้อนเส้น", Color.rgb(238, 229, 213), Color.rgb(70, 62, 52));
        Button clearInk = compactButton("ล้างเส้น", Color.rgb(238, 229, 213), Color.rgb(161, 66, 58));
        Button penColor = compactButton("สีปากกา", Color.rgb(238, 229, 213), Color.rgb(70, 62, 52));
        penWidthButton = compactButton("เส้น 3", Color.rgb(238, 229, 213), Color.rgb(70, 62, 52));
        Button addImage = compactButton("▧ ใส่รูป", Color.rgb(238, 229, 213), Color.rgb(70, 62, 52));
        row.addView(penButton);
        row.addView(undo, smallLeftMargin());
        row.addView(clearInk, smallLeftMargin());
        row.addView(penColor, smallLeftMargin());
        row.addView(penWidthButton, smallLeftMargin());
        row.addView(addImage, smallLeftMargin());
        scroll.addView(row, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        wrap.addView(scroll);

        themeSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, NoteTheme.LABELS);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        themeSpinner.setAdapter(adapter);
        themeSpinner.setSelection(NoteTheme.indexOf(theme));
        wrap.addView(themeSpinner, margin(0, 8, 0, 0));

        penButton.setOnClickListener(view -> {
            boolean enabled = !inkView.isDrawingEnabled();
            inkView.setDrawingEnabled(enabled);
            bodyInput.setCursorVisible(!enabled);
            penButton.setText(enabled ? "✓ กำลังวาด" : "✎ วาด");
            penButton.setBackground(roundRect(enabled ? Color.rgb(255, 184, 165) : Color.rgb(238, 229, 213), 12));
            Toast.makeText(this, enabled ? "ใช้ปากกาหรือนิ้ววาดบนพื้นที่ข้อความ" : "กลับสู่โหมดพิมพ์", Toast.LENGTH_SHORT).show();
        });
        undo.setOnClickListener(view -> inkView.undo());
        clearInk.setOnClickListener(view -> new AlertDialog.Builder(this)
            .setTitle("ล้างเส้นปากกา?")
            .setMessage("เส้นทั้งหมดบนโน้ตใบนี้จะถูกลบ")
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("ล้าง", (dialog, which) -> inkView.clearInk())
            .show());
        penColor.setOnClickListener(view -> choosePenColor());
        penWidthButton.setOnClickListener(view -> cyclePenWidth());
        addImage.setOnClickListener(view -> pickImage());
        themeSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                String selected = NoteTheme.IDS[position];
                boolean changed = !selected.equals(theme);
                theme = selected;
                applyTheme();
                if (changed && "custom".equals(theme)) editCustomColors();
                if (changed) queueSave();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        return wrap;
    }

    private void applySpan(Object span) {
        int start = Math.min(bodyInput.getSelectionStart(), bodyInput.getSelectionEnd());
        int end = Math.max(bodyInput.getSelectionStart(), bodyInput.getSelectionEnd());
        if (start < 0 || start == end) {
            Toast.makeText(this, "เลือกข้อความก่อน แล้วแตะเครื่องมือ", Toast.LENGTH_SHORT).show();
            return;
        }
        bodyInput.getText().setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        queueSave();
    }

    private void clearHighlight() {
        int start = Math.min(bodyInput.getSelectionStart(), bodyInput.getSelectionEnd());
        int end = Math.max(bodyInput.getSelectionStart(), bodyInput.getSelectionEnd());
        if (start < 0 || start == end) {
            Toast.makeText(this, "เลือกข้อความที่ต้องการล้างสี", Toast.LENGTH_SHORT).show();
            return;
        }
        for (BackgroundColorSpan span : bodyInput.getText().getSpans(start, end, BackgroundColorSpan.class)) {
            bodyInput.getText().removeSpan(span);
        }
        queueSave();
    }

    private void choosePenColor() {
        String[] labels = {"น้ำตาล", "ดำ", "แดง", "น้ำเงิน", "เขียว"};
        new AlertDialog.Builder(this)
            .setTitle("สีปากกา")
            .setItems(labels, (dialog, which) -> inkView.setInkColor(PEN_COLORS[which]))
            .show();
    }

    private void cyclePenWidth() {
        String current = penWidthButton.getText().toString();
        float width = current.endsWith("3") ? 6f : current.endsWith("6") ? 10f : 3f;
        inkView.setInkWidth(width);
        penWidthButton.setText("เส้น " + (int) width);
    }

    private void editCustomColors() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), 0, dp(20), 0);
        EditText paper = input("สีกระดาษ เช่น #FFF1A8");
        paper.setText(customColor);
        EditText accent = input("สีขอบ เช่น #F4B942");
        accent.setText(customAccent);
        form.addView(paper);
        form.addView(accent, margin(0, 8, 0, 0));
        new AlertDialog.Builder(this)
            .setTitle("Custom theme")
            .setView(form)
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("ใช้สีนี้", (dialog, which) -> {
                customColor = NoteTheme.hex(NoteTheme.parse(paper.getText().toString().trim(), NoteTheme.paper("sunny", null)));
                customAccent = NoteTheme.hex(NoteTheme.parse(accent.getText().toString().trim(), NoteTheme.accent("sunny", null)));
                applyTheme();
                queueSave();
            })
            .show();
    }

    private void applyTheme() {
        if (noteCard == null) return;
        int paper = NoteTheme.paper(theme, customColor);
        int accent = NoteTheme.accent(theme, customAccent);
        int ink = NoteTheme.ink(theme, customColor);
        GradientDrawable background = roundRect(paper, 18);
        background.setStroke(dp(2), accent);
        noteCard.setBackground(background);
        titleInput.setTextColor(ink);
        titleInput.setHintTextColor(withAlpha(ink, 120));
        bodyInput.setTextColor(ink);
        bodyInput.setHintTextColor(withAlpha(ink, 120));
    }

    private int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private void renderImages() {
        if (imageStrip == null) return;
        imageStrip.removeAllViews();
        for (Map<String, Object> image : new ArrayList<>(images)) {
            String dataUrl = stringValue(image.get("dataUrl"), "");
            FrameLayout frame = new FrameLayout(this);
            ImageView preview = new ImageView(this);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            boolean animated = booleanValue(image.get("animated"), false)
                || "image/gif".equals(image.get("mimeType"))
                || dataUrl.startsWith("data:image/gif");
            if (!setImagePreview(preview, dataUrl, animated)) continue;
            preview.setContentDescription("เปิดรูป " + stringValue(image.get("name"), "จากโน้ต") + " ขนาดเต็ม");
            preview.setOnClickListener(view -> ImageViewerActivity.open(this, noteId, image));
            frame.addView(preview, new FrameLayout.LayoutParams(dp(180), dp(145)));
            if (animated) {
                TextView badge = text(Build.VERSION.SDK_INT >= 28 ? "GIF · กำลังเล่น" : "GIF", 10, Color.WHITE);
                badge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                badge.setPadding(dp(7), dp(3), dp(7), dp(3));
                badge.setBackground(roundRect(Color.argb(190, 45, 41, 39), 12));
                FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
                badgeParams.setMargins(dp(6), 0, 0, dp(6));
                frame.addView(badge, badgeParams);
            }
            Button remove = compactButton("×", Color.rgb(62, 57, 52), Color.WHITE);
            FrameLayout.LayoutParams removeParams = new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP | Gravity.END);
            removeParams.setMargins(0, dp(4), dp(4), 0);
            frame.addView(remove, removeParams);
            remove.setOnClickListener(view -> {
                images.remove(image);
                renderImages();
                queueSave();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(180), dp(145));
            params.setMargins(0, 0, dp(8), 0);
            imageStrip.addView(frame, params);
        }
    }

    private void pickImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, PICK_IMAGE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_IMAGE || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        saveState.setText("กำลังย่อรูป…");
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                Map<String, Object> image = imageFromUri(uri);
                runOnUiThread(() -> {
                    images.add(image);
                    if (estimatedPayloadSize() > CLOUD_PAYLOAD_LIMIT) {
                        images.remove(image);
                        saveState.setText("รูปใหญ่เกินขนาด sync");
                        Toast.makeText(this, "โน้ตจะเกินขนาด sync 880 KB กรุณาใช้รูปที่เล็กลง", Toast.LENGTH_LONG).show();
                        return;
                    }
                    renderImages();
                    queueSave();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    saveState.setText("เพิ่มรูปไม่สำเร็จ");
                    Toast.makeText(this, "อ่านรูปไม่สำเร็จ: " + error.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private Map<String, Object> imageFromUri(Uri uri) throws Exception {
        String name = displayName(uri);
        String sourceMime = getContentResolver().getType(uri);
        boolean gif = "image/gif".equalsIgnoreCase(sourceMime) || name.toLowerCase(Locale.ROOT).endsWith(".gif");
        if (gif) {
            byte[] bytes;
            try (InputStream stream = getContentResolver().openInputStream(uri)) {
                bytes = readBytes(stream);
            }
            if (bytes.length > GIF_FILE_LIMIT) {
                throw new IllegalArgumentException("GIF ใหญ่เกิน " + (GIF_FILE_LIMIT / 1000) + " KB");
            }
            Map<String, Object> result = new HashMap<>();
            result.put("id", UUID.randomUUID().toString());
            result.put("name", name);
            result.put("mimeType", "image/gif");
            result.put("animated", true);
            result.put("dataUrl", "data:image/gif;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP));
            return result;
        }
        long originalSize = sourceSize(uri);
        if (originalSize > 0 && originalSize <= GIF_FILE_LIMIT && sourceMime != null && sourceMime.startsWith("image/")) {
            byte[] bytes;
            try (InputStream stream = getContentResolver().openInputStream(uri)) {
                bytes = readBytes(stream);
            }
            Map<String, Object> result = new HashMap<>();
            result.put("id", UUID.randomUUID().toString());
            result.put("name", name);
            result.put("mimeType", sourceMime);
            result.put("animated", false);
            result.put("dataUrl", "data:" + sourceMime + ";base64," + Base64.encodeToString(bytes, Base64.NO_WRAP));
            return result;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, bounds);
        }
        int sample = 1;
        while (Math.max(bounds.outWidth / sample, bounds.outHeight / sample) > 1600) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap source;
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            source = BitmapFactory.decodeStream(stream, null, options);
        }
        if (source == null) throw new IllegalArgumentException("ไฟล์รูปไม่ถูกต้อง");
        float scale = Math.min(1f, 1280f / Math.max(source.getWidth(), source.getHeight()));
        Bitmap resized = scale < 1f
            ? Bitmap.createScaledBitmap(source, Math.max(1, Math.round(source.getWidth() * scale)), Math.max(1, Math.round(source.getHeight() * scale)), true)
            : source;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Bitmap.CompressFormat format = Build.VERSION.SDK_INT >= 30 ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP;
        resized.compress(format, 72, output);
        if (resized != source) resized.recycle();
        source.recycle();
        Map<String, Object> result = new HashMap<>();
        result.put("id", UUID.randomUUID().toString());
        result.put("name", name);
        result.put("mimeType", "image/webp");
        result.put("animated", false);
        result.put("dataUrl", "data:image/webp;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP));
        return result;
    }

    private byte[] readBytes(InputStream stream) throws Exception {
        if (stream == null) throw new IllegalArgumentException("เปิดไฟล์ไม่ได้");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[16_384];
        int read;
        while ((read = stream.read(buffer)) != -1) output.write(buffer, 0, read);
        return output.toByteArray();
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        } catch (Exception ignored) {}
        return "รูปจากมือถือ.webp";
    }

    private long sourceSize(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getLong(0);
        } catch (Exception ignored) {}
        return -1;
    }

    private boolean setImagePreview(ImageView preview, String dataUrl, boolean animated) {
        return ImageTools.setPreview(preview, dataUrl, animated);
    }

    private byte[] bytesFromDataUrl(String dataUrl) {
        return ImageTools.bytesFromDataUrl(dataUrl);
    }

    private void chooseReminder() {
        Calendar calendar = Calendar.getInstance();
        if (reminderAt != null) {
            try { calendar.setTimeInMillis(Instant.parse(reminderAt).toEpochMilli()); } catch (Exception ignored) {}
        } else {
            calendar.add(Calendar.HOUR_OF_DAY, 1);
        }
        new DatePickerDialog(this, (datePicker, year, month, day) -> {
            calendar.set(Calendar.YEAR, year);
            calendar.set(Calendar.MONTH, month);
            calendar.set(Calendar.DAY_OF_MONTH, day);
            new TimePickerDialog(this, (timePicker, hour, minute) -> {
                calendar.set(Calendar.HOUR_OF_DAY, hour);
                calendar.set(Calendar.MINUTE, minute);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                reminderAt = Instant.ofEpochMilli(calendar.getTimeInMillis()).toString();
                note.put("reminderFiredAt", null);
                renderReminder();
                queueSave();
            }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), true).show();
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void renderReminder() {
        if (reminderText == null) return;
        if (reminderAt == null) {
            reminderText.setText("ยังไม่ได้ตั้งการแจ้งเตือน");
            return;
        }
        try {
            String formatted = DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", new Locale("th", "TH"))
                .format(Instant.parse(reminderAt).atZone(ZoneId.systemDefault()));
            reminderText.setText("⏰ เตือน " + formatted);
        } catch (Exception error) {
            reminderText.setText("เวลาแจ้งเตือนไม่ถูกต้อง");
        }
    }

    private void queueSave() {
        if (!listenersReady) return;
        saveState.setText("ยังไม่ได้บันทึก…");
        saveHandler.removeCallbacks(autoSave);
        saveHandler.postDelayed(autoSave, 700);
    }

    private void save(boolean finishAfter) {
        if (document == null || titleInput == null) {
            if (finishAfter) finish();
            return;
        }
        saveHandler.removeCallbacks(autoSave);
        finishAfterSave |= finishAfter;
        if (saveInProgress) {
            saveAgain = true;
            return;
        }
        populateNote();
        if (estimatedPayloadSize() > CLOUD_PAYLOAD_LIMIT) {
            saveState.setText("โน้ตใหญ่เกินขนาด sync");
            Toast.makeText(this, "โน้ตเกิน 880 KB กรุณาลดรูปหรือเส้นปากกา", Toast.LENGTH_LONG).show();
            return;
        }
        saveInProgress = true;
        saveState.setText("กำลังบันทึก…");
        Map<String, Object> snapshot = new HashMap<>(note);
        document.set(snapshot)
            .addOnSuccessListener(unused -> {
                saveInProgress = false;
                saveState.setText("บันทึกแล้ว ✓");
                if (note.get("reminderFiredAt") == null) {
                    ReminderScheduler.schedule(
                        this, user.getUid(), noteId, reminderAt,
                        stringValue(note.get("title"), "YoIt"), bodyInput.getText().toString().trim()
                    );
                } else {
                    ReminderScheduler.cancel(this, noteId);
                }
                if (saveAgain) {
                    saveAgain = false;
                    save(finishAfterSave);
                } else if (finishAfterSave) {
                    finish();
                }
            })
            .addOnFailureListener(error -> {
                saveInProgress = false;
                saveState.setText("บันทึกไม่สำเร็จ");
                Toast.makeText(this, "บันทึกไม่สำเร็จ: " + error.getLocalizedMessage(), Toast.LENGTH_LONG).show();
            });
    }

    private void populateNote() {
        long now = System.currentTimeMillis();
        note.put("id", noteId);
        note.put("title", titleInput.getText().toString().trim().isEmpty() ? "ไม่มีชื่อ" : titleInput.getText().toString().trim());
        note.put("html", Html.toHtml(bodyInput.getText(), Html.TO_HTML_PARAGRAPH_LINES_CONSECUTIVE));
        note.put("theme", theme);
        note.put("customColor", customColor);
        note.put("customAccent", customAccent);
        note.put("alwaysOnTop", pinCheck.isChecked());
        note.put("reminderAt", reminderAt);
        if (!note.containsKey("reminderFiredAt")) note.put("reminderFiredAt", null);
        note.put("images", new ArrayList<>(images));
        note.put("strokes", inkView.toFirestore());
        if (!(note.get("position") instanceof Map<?, ?>)) {
            Map<String, Object> position = new HashMap<>();
            position.put("width", 390L);
            position.put("height", 470L);
            note.put("position", position);
        }
        if (!(note.get("createdAt") instanceof Number)) note.put("createdAt", now);
        note.put("updatedAt", now);
        note.put("deletedAt", null);
    }

    private int estimatedPayloadSize() {
        int size = 1500;
        if (titleInput != null) size += titleInput.length() * 2;
        if (bodyInput != null) size += bodyInput.length() * 3;
        for (Map<String, Object> image : images) size += stringValue(image.get("dataUrl"), "").length();
        if (inkView != null) size += inkView.toFirestore().toString().length() * 2;
        return size;
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
            .setTitle("ลบโน้ตใบนี้?")
            .setMessage("การลบจะ sync ไป Desktop และอุปกรณ์อื่นด้วย")
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("ลบ", (dialog, which) -> {
                long now = System.currentTimeMillis();
                populateNote();
                note.put("deletedAt", now);
                note.put("updatedAt", now);
                saveHandler.removeCallbacks(autoSave);
                document.set(new HashMap<>(note)).addOnSuccessListener(unused -> {
                    ReminderScheduler.cancel(this, noteId);
                    WidgetStore.setSelected(this, noteId, false);
                    WidgetStore.updateWidgets(this);
                    finish();
                }).addOnFailureListener(error -> Toast.makeText(this, "ลบไม่สำเร็จ: " + error.getLocalizedMessage(), Toast.LENGTH_LONG).show());
            })
            .show();
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        save(true);
    }

    @Override
    protected void onDestroy() {
        saveHandler.removeCallbacks(autoSave);
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        }
        super.onDestroy();
    }

    private Map<String, Object> makeNote(String id) {
        long now = System.currentTimeMillis();
        Map<String, Object> value = new HashMap<>();
        value.put("id", id);
        value.put("title", "โน้ตใหม่ ✨");
        value.put("html", "<p>เขียนอะไรดีนะ…</p>");
        value.put("theme", "sunny");
        value.put("customColor", "#fff1a8");
        value.put("customAccent", "#f4b942");
        value.put("alwaysOnTop", true);
        value.put("reminderAt", null);
        value.put("reminderFiredAt", null);
        value.put("images", new ArrayList<>());
        value.put("strokes", new ArrayList<>());
        Map<String, Object> position = new HashMap<>();
        position.put("width", 390L);
        position.put("height", 470L);
        value.put("position", position);
        value.put("createdAt", now);
        value.put("updatedAt", now);
        value.put("deletedAt", null);
        return value;
    }

    private TextView sectionLabel(String value) {
        TextView label = text(value, 13, Color.rgb(118, 102, 82));
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private Button formatButton(String value) {
        return compactButton(value, Color.WHITE, Color.rgb(70, 62, 52));
    }

    private Button compactButton(String value, int background, int foreground) {
        Button button = button(value, background, foreground);
        button.setMinWidth(dp(44));
        button.setPadding(dp(11), 0, dp(11), 0);
        return button;
    }

    private Button button(String value, int background, int foreground) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(foreground);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setBackground(roundRect(background, 12));
        return button;
    }

    private EditText input(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setTextSize(15);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setBackground(roundRect(Color.rgb(249, 246, 240), 10));
        input.setMinHeight(dp(48));
        return input;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setLineSpacing(0, 1.15f);
        return view;
    }

    private GradientDrawable roundRect(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private LinearLayout.LayoutParams margin(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private LinearLayout.LayoutParams smallLeftMargin() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        params.setMargins(dp(6), 0, 0, 0);
        return params;
    }

    private LinearLayout.LayoutParams weightedMargin(int left) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1);
        params.setMargins(dp(left), 0, 0, 0);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String stringValue(Object value, String fallback) {
        return value instanceof String && !((String) value).isEmpty() ? (String) value : fallback;
    }

    private static String nullableString(Object value) {
        return value instanceof String && !((String) value).isEmpty() ? (String) value : null;
    }

    private static boolean booleanValue(Object value, boolean fallback) {
        return value instanceof Boolean ? (Boolean) value : fallback;
    }
}
