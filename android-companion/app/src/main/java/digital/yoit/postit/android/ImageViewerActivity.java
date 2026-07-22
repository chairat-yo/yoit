package digital.yoit.postit.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.io.OutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

public class ImageViewerActivity extends Activity {
    private static final int SAVE_IMAGE = 74;
    private static final String EXTRA_NOTE_ID = "note_id";
    private static final String EXTRA_IMAGE_ID = "image_id";
    private static final Map<String, Map<String, Object>> TRANSIENT_IMAGES = new ConcurrentHashMap<>();

    private Map<String, Object> image;
    private ImageView imageView;
    private TextView details;

    public static void open(Activity source, String noteId, Map<String, Object> image) {
        String imageId = stringValue(image.get("id"), "image");
        TRANSIENT_IMAGES.put(key(noteId, imageId), new HashMap<>(image));
        Intent intent = new Intent(source, ImageViewerActivity.class);
        intent.putExtra(EXTRA_NOTE_ID, noteId);
        intent.putExtra(EXTRA_IMAGE_ID, imageId);
        source.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildScreen();
        String noteId = getIntent().getStringExtra(EXTRA_NOTE_ID);
        String imageId = getIntent().getStringExtra(EXTRA_IMAGE_ID);
        image = TRANSIENT_IMAGES.remove(key(noteId, imageId));
        if (image != null) {
            renderImage();
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || noteId == null || imageId == null) {
            showMissing();
            return;
        }
        FirebaseFirestore.getInstance().collection("users").document(user.getUid()).collection("notes").document(noteId).get()
            .addOnSuccessListener(snapshot -> {
                Object raw = snapshot.get("images");
                if (raw instanceof List<?>) {
                    for (Object item : (List<?>) raw) {
                        if (!(item instanceof Map<?, ?>)) continue;
                        @SuppressWarnings("unchecked") Map<String, Object> candidate = new HashMap<>((Map<String, Object>) item);
                        if (imageId.equals(stringValue(candidate.get("id"), ""))) {
                            image = candidate;
                            renderImage();
                            return;
                        }
                    }
                }
                showMissing();
            })
            .addOnFailureListener(error -> showMissing());
    }

    private void buildScreen() {
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.rgb(27, 29, 38)));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(27, 29, 38));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(12), dp(10));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("รูปจาก YoIt", 17, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        details = text("กำลังเปิดรูป…", 11, Color.rgb(174, 178, 192));
        titles.addView(title);
        titles.addView(details);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button save = button("⇩ บันทึก", Color.rgb(255, 115, 92));
        Button close = button("×", Color.rgb(61, 64, 78));
        header.addView(save, new LinearLayout.LayoutParams(dp(108), dp(46)));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(dp(48), dp(46));
        closeParams.setMargins(dp(8), 0, 0, 0);
        header.addView(close, closeParams);
        root.addView(header);

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.rgb(34, 36, 47));
        imageView = new ImageView(this);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imageView.setBackgroundColor(Color.TRANSPARENT);
        stage.addView(imageView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        TextView hint = text("แตะรูปเพื่อสลับระหว่างพอดีจอกับขนาด 100%", 11, Color.rgb(174, 178, 192));
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(12), dp(10), dp(12), dp(12));
        root.addView(hint);
        setContentView(root);

        imageView.setOnClickListener(view -> imageView.setScaleType(
            imageView.getScaleType() == ImageView.ScaleType.FIT_CENTER ? ImageView.ScaleType.CENTER : ImageView.ScaleType.FIT_CENTER
        ));
        close.setOnClickListener(view -> finish());
        save.setOnClickListener(view -> chooseSaveLocation());
    }

    private void renderImage() {
        String dataUrl = stringValue(image.get("dataUrl"), "");
        if (!ImageTools.setPreview(imageView, dataUrl, ImageTools.isAnimated(image))) {
            showMissing();
            return;
        }
        byte[] bytes = ImageTools.bytesFromDataUrl(dataUrl);
        String size = bytes == null ? "" : " · " + formatBytes(bytes.length);
        details.setText(stringValue(image.get("name"), "รูปจาก YoIt") + size + " · ไฟล์ที่เก็บในโน้ต");
    }

    private void chooseSaveLocation() {
        if (image == null) return;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(ImageTools.mimeType(image));
        intent.putExtra(Intent.EXTRA_TITLE, ImageTools.safeFileName(image));
        startActivityForResult(intent, SAVE_IMAGE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != SAVE_IMAGE || resultCode != RESULT_OK || data == null || data.getData() == null || image == null) return;
        Uri target = data.getData();
        byte[] bytes = ImageTools.bytesFromDataUrl(stringValue(image.get("dataUrl"), ""));
        if (bytes == null) return;
        Executors.newSingleThreadExecutor().execute(() -> {
            try (OutputStream output = getContentResolver().openOutputStream(target)) {
                if (output == null) throw new IllegalStateException("เปิดไฟล์ปลายทางไม่ได้");
                output.write(bytes);
                runOnUiThread(() -> Toast.makeText(this, "บันทึกรูปลงเครื่องแล้ว", Toast.LENGTH_LONG).show());
            } catch (Exception error) {
                runOnUiThread(() -> Toast.makeText(this, "บันทึกรูปไม่สำเร็จ: " + error.getLocalizedMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void showMissing() {
        details.setText("ไม่พบรูปนี้");
        Toast.makeText(this, "ไม่พบรูปที่ต้องการเปิด", Toast.LENGTH_LONG).show();
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private Button button(String value, int background) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(Color.WHITE);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setBackgroundColor(background);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double value = bytes / 1024d;
        if (value < 1024) return String.format(java.util.Locale.US, "%.1f KiB", value);
        return String.format(java.util.Locale.US, "%.2f MiB", value / 1024d);
    }

    private static String key(String noteId, String imageId) {
        return String.valueOf(noteId) + ":" + String.valueOf(imageId);
    }

    private static String stringValue(Object value, String fallback) {
        return value instanceof String && !((String) value).isEmpty() ? (String) value : fallback;
    }
}
