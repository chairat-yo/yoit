package digital.yoit.postit.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Html;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    private static final String ACCOUNT_PREFS = "yoit_account";
    private static final long FIRESTORE_FREE_BYTES = 1024L * 1024L * 1024L;
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private LinearLayout root;
    private TextView status;
    private ListenerRegistration noteListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        requestNotificationPermission();
        showScreen();
    }

    @Override
    protected void onDestroy() {
        removeNoteListener();
        super.onDestroy();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 72);
        }
    }

    private void showScreen() {
        removeNoteListener();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(255, 250, 240));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(30), dp(18), dp(40));
        scroll.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        TextView eyebrow = text("MY LITTLE THOUGHTS", 11, Color.rgb(139, 125, 105));
        eyebrow.setLetterSpacing(.15f);
        root.addView(eyebrow);
        TextView title = text("YoIt! 🌼", 34, Color.rgb(64, 59, 53));
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        root.addView(title, margin(-2, 0, 0, 5));
        TextView subtitle = text("สร้างและแก้ไข post-it จากมือถือได้แล้ว", 14, Color.rgb(106, 91, 73));
        root.addView(subtitle, margin(0, 0, 0, 7));
        status = text("", 13, Color.rgb(125, 111, 94));
        root.addView(status, margin(0, 0, 0, 16));

        FirebaseUser user = auth.getCurrentUser();
        if (user == null) showLogin(); else showNotes(user);
    }

    private void showLogin() {
        status.setText("เข้าสู่ระบบด้วยบัญชีเดียวกับ Desktop แล้ว session จะถูกจำไว้ในเครื่องนี้");
        EditText email = input("อีเมล", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(getSharedPreferences(ACCOUNT_PREFS, MODE_PRIVATE).getString("last_email", ""));
        EditText password = input("รหัสผ่าน (อย่างน้อย 6 ตัว)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(email, margin(0, 0, 0, 10));
        root.addView(password, margin(0, 0, 0, 14));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button signIn = button("เข้าสู่ระบบ", Color.rgb(255, 115, 92), Color.WHITE);
        Button register = button("สร้างบัญชี", Color.rgb(238, 229, 213), Color.rgb(70, 62, 52));
        buttons.addView(signIn, new LinearLayout.LayoutParams(0, dp(48), 1));
        buttons.addView(register, weightedMargin(10));
        root.addView(buttons);

        signIn.setOnClickListener(view -> authenticate(email, password, false));
        register.setOnClickListener(view -> authenticate(email, password, true));
    }

    private void authenticate(EditText email, EditText password, boolean register) {
        String emailValue = email.getText().toString().trim();
        String passwordValue = password.getText().toString();
        if (emailValue.isEmpty() || passwordValue.length() < 6) {
            status.setText("กรุณาใส่อีเมลและรหัสผ่านอย่างน้อย 6 ตัว");
            return;
        }
        getSharedPreferences(ACCOUNT_PREFS, MODE_PRIVATE).edit().putString("last_email", emailValue).apply();
        status.setText("กำลังเชื่อมต่อ…");
        (register
            ? auth.createUserWithEmailAndPassword(emailValue, passwordValue)
            : auth.signInWithEmailAndPassword(emailValue, passwordValue))
            .addOnSuccessListener(result -> showScreen())
            .addOnFailureListener(error -> status.setText("เชื่อมต่อไม่สำเร็จ: " + error.getLocalizedMessage()));
    }

    private void showNotes(FirebaseUser user) {
        status.setText("ซิงก์เป็น " + user.getEmail() + " · แตะโน้ตเพื่อแก้ไข");

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button create = button("＋ สร้าง Post-it", Color.rgb(255, 115, 92), Color.WHITE);
        Button signOut = button("ออกจากระบบ", Color.rgb(238, 229, 213), Color.rgb(70, 62, 52));
        actions.addView(create, new LinearLayout.LayoutParams(0, dp(50), 1.25f));
        actions.addView(signOut, weightedMargin(10));
        root.addView(actions, margin(0, 0, 0, 18));
        create.setOnClickListener(view -> {
            Intent intent = new Intent(this, NoteEditorActivity.class);
            intent.putExtra(NoteEditorActivity.EXTRA_NEW_NOTE, true);
            startActivity(intent);
        });
        signOut.setOnClickListener(view -> {
            auth.signOut();
            showScreen();
        });

        LinearLayout usageCard = new LinearLayout(this);
        usageCard.setOrientation(LinearLayout.VERTICAL);
        usageCard.setPadding(dp(15), dp(13), dp(15), dp(13));
        usageCard.setBackground(roundRect(Color.WHITE, 16));
        LinearLayout usageHeading = new LinearLayout(this);
        usageHeading.setGravity(Gravity.CENTER_VERTICAL);
        TextView usageTitle = text("Firebase Free · พื้นที่ YoIt", 14, Color.rgb(70, 62, 52));
        usageTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView usagePercent = text("0%", 13, Color.rgb(255, 100, 79));
        usagePercent.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        usageHeading.addView(usageTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        usageHeading.addView(usagePercent);
        usageCard.addView(usageHeading);
        ProgressBar usageProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        usageProgress.setMax(10_000);
        usageCard.addView(usageProgress, margin(0, 7, 0, 5));
        TextView usageNumbers = text("ใช้ประมาณ 0 B · เหลือประมาณ 1.00 GiB", 12, Color.rgb(109, 96, 80));
        usageCard.addView(usageNumbers);
        TextView usageLimits = text("1 GiB · อ่าน 50,000/วัน · เขียน 20,000/วัน · ลบ 20,000/วัน · ส่งออก 10 GiB/เดือน", 10, Color.rgb(132, 119, 102));
        usageCard.addView(usageLimits, margin(0, 4, 0, 0));
        TextView usageNote = text("ค่าประมาณจากโน้ต YoIt เท่านั้น ไม่รวมแอปอื่นและ Firestore index overhead", 10, Color.rgb(150, 137, 120));
        usageCard.addView(usageNote, margin(0, 2, 0, 0));
        root.addView(usageCard, margin(0, 0, 0, 15));

        TextView widgetHelp = text("☑ เลือกโน้ตที่ต้องการแสดงบน Home Screen widget", 13, Color.rgb(118, 101, 81));
        root.addView(widgetHelp, margin(0, 0, 0, 10));
        ProgressBar progress = new ProgressBar(this);
        root.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        root.addView(notes);

        noteListener = db.collection("users").document(user.getUid()).collection("notes")
            .addSnapshotListener((snapshot, error) -> {
                progress.setVisibility(View.GONE);
                if (error != null) {
                    status.setText("อ่านโน้ตไม่สำเร็จ: " + error.getLocalizedMessage());
                    return;
                }
                notes.removeAllViews();
                if (snapshot == null) return;
                List<DocumentSnapshot> documents = new ArrayList<>(snapshot.getDocuments());
                long usedBytes = 0;
                for (DocumentSnapshot document : documents) usedBytes += estimateValue(document.getData());
                renderCloudUsage(usedBytes, usageNumbers, usagePercent, usageProgress);
                documents.removeIf(document -> document.get("deletedAt") != null);
                documents.sort(Comparator.comparingLong(this::updatedAt).reversed());
                if (documents.isEmpty()) {
                    TextView empty = text("ยังไม่มีโน้ต — แตะ “สร้าง Post-it” เพื่อเริ่มใบแรก ✨", 15, Color.rgb(120, 106, 88));
                    empty.setGravity(Gravity.CENTER);
                    notes.addView(empty, margin(0, 24, 0, 0));
                    return;
                }
                for (DocumentSnapshot document : documents) {
                    addNoteCard(notes, user, document);
                    scheduleReminder(user, document);
                }
                WidgetStore.updateWidgets(this);
            });
    }

    private void scheduleReminder(FirebaseUser user, DocumentSnapshot document) {
        String reminder = document.getString("reminderAt");
        if (reminder == null || document.get("reminderFiredAt") != null) {
            ReminderScheduler.cancel(this, document.getId());
            return;
        }
        String html = stringValue(document.get("html"), "");
        String body = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim();
        ReminderScheduler.schedule(
            this, user.getUid(), document.getId(), reminder,
            stringValue(document.get("title"), "YoIt"), body
        );
    }

    private long updatedAt(DocumentSnapshot document) {
        Long value = document.getLong("updatedAt");
        return value == null ? 0 : value;
    }

    private void addNoteCard(LinearLayout parent, FirebaseUser user, DocumentSnapshot document) {
        String id = document.getId();
        String title = stringValue(document.get("title"), "ไม่มีชื่อ");
        String html = stringValue(document.get("html"), "");
        String body = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim();
        String theme = stringValue(document.get("theme"), "sunny");
        String customColor = stringValue(document.get("customColor"), "#FFF1A8");
        String customAccent = stringValue(document.get("customAccent"), "#F4B942");
        int paper = NoteTheme.paper(theme, customColor);
        int ink = NoteTheme.ink(theme, customColor);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(10), dp(13), dp(12));
        GradientDrawable background = roundRect(paper, 16);
        background.setStroke(dp(2), NoteTheme.accent(theme, customAccent));
        card.setBackground(background);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        CheckBox widget = new CheckBox(this);
        widget.setText("Widget");
        widget.setTextColor(ink);
        widget.setChecked(WidgetStore.isSelected(this, id));
        TextView titleView = text((booleanValue(document.get("alwaysOnTop"), true) ? "📌 " : "") + title, 17, ink);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        Button delete = compactButton("×", Color.TRANSPARENT, ink);
        header.addView(widget, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)));
        header.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(delete, new LinearLayout.LayoutParams(dp(42), dp(42)));
        card.addView(header);

        TextView bodyView = text(body.isEmpty() ? "โน้ตว่าง" : body, 14, ink);
        bodyView.setMaxLines(4);
        card.addView(bodyView, margin(0, 2, 0, 6));

        Object rawImages = document.get("images");
        int imageCount = rawImages instanceof List<?> ? ((List<?>) rawImages).size() : 0;
        if (rawImages instanceof List<?> && !((List<?>) rawImages).isEmpty() && ((List<?>) rawImages).get(0) instanceof Map<?, ?>) {
            @SuppressWarnings("unchecked") Map<String, Object> image = new HashMap<>((Map<String, Object>) ((List<?>) rawImages).get(0));
            String dataUrl = stringValue(image.get("dataUrl"), "");
            ImageView imagePreview = new ImageView(this);
            imagePreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            imagePreview.setContentDescription("เปิดรูปขนาดเต็ม");
            if (ImageTools.setPreview(imagePreview, dataUrl, ImageTools.isAnimated(image))) {
                FrameLayout frame = new FrameLayout(this);
                frame.addView(imagePreview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));
                TextView expand = text("⛶ แตะเพื่อดูรูปเต็ม", 10, Color.WHITE);
                expand.setPadding(dp(8), dp(4), dp(8), dp(4));
                expand.setBackground(roundRect(Color.argb(190, 40, 38, 38), 12));
                FrameLayout.LayoutParams expandParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
                expandParams.setMargins(0, 0, dp(7), dp(7));
                frame.addView(expand, expandParams);
                card.addView(frame, margin(0, 4, 0, 8));
                imagePreview.setOnClickListener(view -> ImageViewerActivity.open(this, id, image));
            }
        }

        LinearLayout meta = new LinearLayout(this);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        String reminder = document.getString("reminderAt");
        String detail = (imageCount > 0 ? "▧ " + imageCount + " รูป  " : "") + (reminder == null ? "" : "⏰ " + formatReminder(reminder));
        TextView detailView = text(detail, 12, withAlpha(ink, 180));
        Button edit = compactButton("แก้ไข ›", Color.argb(38, Color.red(ink), Color.green(ink), Color.blue(ink)), ink);
        meta.addView(detailView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        meta.addView(edit, new LinearLayout.LayoutParams(dp(86), dp(40)));
        card.addView(meta);
        parent.addView(card, margin(0, 0, 0, 12));

        View.OnClickListener open = view -> {
            Intent intent = new Intent(this, NoteEditorActivity.class);
            intent.putExtra(NoteEditorActivity.EXTRA_NOTE_ID, id);
            startActivity(intent);
        };
        card.setOnClickListener(open);
        edit.setOnClickListener(open);
        widget.setOnClickListener(view -> {
            WidgetStore.setSelected(this, id, widget.isChecked());
            if (widget.isChecked()) WidgetStore.cache(this, document);
            WidgetStore.updateWidgets(this);
        });
        if (widget.isChecked()) WidgetStore.cache(this, document);
        delete.setOnClickListener(view -> confirmDelete(user, document));
    }

    private void confirmDelete(FirebaseUser user, DocumentSnapshot document) {
        new AlertDialog.Builder(this)
            .setTitle("ลบโน้ตใบนี้?")
            .setMessage("การลบจะ sync ไป Desktop และอุปกรณ์อื่นด้วย")
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("ลบ", (dialog, which) -> {
                long now = System.currentTimeMillis();
                Map<String, Object> updates = new HashMap<>();
                updates.put("deletedAt", now);
                updates.put("updatedAt", now);
                db.collection("users").document(user.getUid()).collection("notes").document(document.getId())
                    .update(updates)
                    .addOnSuccessListener(unused -> {
                        ReminderScheduler.cancel(this, document.getId());
                        WidgetStore.setSelected(this, document.getId(), false);
                        WidgetStore.updateWidgets(this);
                    })
                    .addOnFailureListener(error -> status.setText("ลบไม่สำเร็จ: " + error.getLocalizedMessage()));
            })
            .show();
    }

    private String formatReminder(String value) {
        try {
            return DateTimeFormatter.ofPattern("d MMM · HH:mm", new Locale("th", "TH"))
                .format(Instant.parse(value).atZone(ZoneId.systemDefault()));
        } catch (Exception ignored) {
            return "ตั้งเวลาแล้ว";
        }
    }

    private void removeNoteListener() {
        if (noteListener != null) {
            noteListener.remove();
            noteListener = null;
        }
    }

    private void renderCloudUsage(long usedBytes, TextView numbers, TextView percentView, ProgressBar progress) {
        long used = Math.max(0, usedBytes);
        long remaining = Math.max(0, FIRESTORE_FREE_BYTES - used);
        double percent = Math.min(100d, used * 100d / FIRESTORE_FREE_BYTES);
        numbers.setText("ใช้ประมาณ " + formatBytes(used) + " · เหลือประมาณ " + formatBytes(remaining));
        percentView.setText(percent > 0 && percent < .01 ? "<0.01%" : String.format(Locale.US, "%.2f%%", percent));
        int value = (int) Math.round(percent * 100);
        progress.setProgress(used > 0 ? Math.max(1, value) : 0);
    }

    private long estimateValue(Object value) {
        if (value == null) return 1;
        if (value instanceof String) return ((String) value).getBytes(StandardCharsets.UTF_8).length;
        if (value instanceof Number) return 8;
        if (value instanceof Boolean) return 1;
        if (value instanceof Map<?, ?>) {
            long total = 16;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                total += String.valueOf(entry.getKey()).getBytes(StandardCharsets.UTF_8).length;
                total += estimateValue(entry.getValue());
            }
            return total;
        }
        if (value instanceof List<?>) {
            long total = 16;
            for (Object item : (List<?>) value) total += estimateValue(item);
            return total;
        }
        return String.valueOf(value).getBytes(StandardCharsets.UTF_8).length;
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double value = bytes / 1024d;
        if (value < 1024) return String.format(Locale.US, value >= 100 ? "%.0f KiB" : value >= 10 ? "%.1f KiB" : "%.2f KiB", value);
        value /= 1024d;
        if (value < 1024) return String.format(Locale.US, value >= 100 ? "%.0f MiB" : value >= 10 ? "%.1f MiB" : "%.2f MiB", value);
        return String.format(Locale.US, "%.2f GiB", value / 1024d);
    }

    private EditText input(String hint, int inputType) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setInputType(inputType);
        input.setSingleLine(true);
        input.setPadding(dp(14), 0, dp(14), 0);
        input.setBackground(roundRect(Color.WHITE, 13));
        input.setTextSize(15);
        input.setMinHeight(dp(52));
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

    private Button compactButton(String value, int background, int foreground) {
        Button button = button(value, background, foreground);
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setMinWidth(dp(40));
        return button;
    }

    private Button button(String value, int background, int foreground) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(foreground);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setBackground(roundRect(background, 13));
        return button;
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

    private LinearLayout.LayoutParams weightedMargin(int left) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1);
        params.setMargins(dp(left), 0, 0, 0);
        return params;
    }

    private int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String stringValue(Object value, String fallback) {
        return value instanceof String && !((String) value).isEmpty() ? (String) value : fallback;
    }

    private static boolean booleanValue(Object value, boolean fallback) {
        return value instanceof Boolean ? (Boolean) value : fallback;
    }
}
